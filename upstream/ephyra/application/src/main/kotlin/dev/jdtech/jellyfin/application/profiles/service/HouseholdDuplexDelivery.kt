package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdRevision
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One authenticated bidirectional exchange, at most one durable update each
 * way. Initiator sends first, responder sends second; no simultaneous send
 * deadlock and no unauthenticated empty-queue status. Fresh mutual nonces
 * bind control frames to this connection. Existing encrypted packet and
 * durable ACK protocol remains authoritative for each queue head.
 * No listener/discovery or background lifecycle. Both sides explicitly paired.
 */
class HouseholdDuplexDelivery(private val store:HouseholdPairedStore,
    secret:ByteArray,private val pairing:String,private val local:String,private val peer:String,
    private val io:CoroutineDispatcher=Dispatchers.IO,
    private val nanoTime:()->Long=System::nanoTime):AutoCloseable {
    init {
        require(secret.size==32&&local!=peer)
        HouseholdRevision(1,pairing);HouseholdRevision(1,local);HouseholdRevision(1,peer)
    }
    private val key=secret.copyOf()
    private val envelope=HouseholdPeerEnvelope(secret,pairing,local,peer)
    private val lock=Mutex()
    private val random=SecureRandom()
    @Volatile private var closed=false
    data class Result(val sent:Boolean,val received:Boolean)
    private fun tag(k:ByteArray,bytes:ByteArray):ByteArray {
        val mac=Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(k,"HmacSHA256"))
        return mac.doFinal(bytes)
    }
    private fun transcript(client:String,server:String,cn:ByteArray,sn:ByteArray)=
        "eRKVision/household-duplex/v1/$pairing/$client/$server/".encodeToByteArray()+cn+sn
    private class Wire(val socket:Socket,private val clock:()->Long) {
        private val start=clock()
        private val input=socket.getInputStream()
        private val output=socket.getOutputStream()
        private fun remaining(){
            val left=15_000_000_000L-(clock()-start)
            if(left<=0)throw SocketTimeoutException("Duplex exchange deadline")
            socket.soTimeout=(left/1_000_000).coerceIn(1,5000).toInt()
        }
        fun read(size:Int):ByteArray {
            require(size in 0..8259)
            val bytes=ByteArray(size)
            var offset=0
            while(offset<size){
                remaining()
                val n=input.read(bytes,offset,size-offset)
                require(n>0){"Truncated duplex frame"}
                offset+=n
            }
            return bytes
        }
        fun write(bytes:ByteArray){
            require(bytes.size in 1..8259)
            remaining()
            output.write(bytes);output.flush()
        }
        fun eof(){remaining();require(input.read()==-1){"Trailing duplex data"}}
    }
    /** Session authentication is separate from the data envelope. Every
     * empty/data/ack frame is bound to exact direction and ordered step. */
    private inner class Session(private val wire:Wire,private val session:ByteArray):AutoCloseable {
        fun send(step:Int,body:ByteArray){
            require(validSize(step,body.size))
            val frame=ByteBuffer.allocate(5+body.size).put(step.toByte()).putInt(body.size).put(body).array()
            wire.write(frame+tag(session,frame))
        }
        fun receive(step:Int):ByteArray {
            val head=wire.read(5)
            val size=ByteBuffer.wrap(head,1,4).int
            require(head[0].toInt()==step&&validSize(step,size)){"Unexpected duplex frame"}
            val body=wire.read(size)
            require(MessageDigest.isEqual(tag(session,head+body),wire.read(32))){"Duplex frame authentication failed"}
            return body
        }
        override fun close(){session.fill(0)}
    }
    private fun validSize(step:Int,size:Int):Boolean=when(step){
        1,3->size==0||size in 30..8221
        2,4->size==0||size==73
        else->false
    }
    private fun authenticate(wire:Wire,client:Boolean):Session {
        val clientId=if(client)local else peer
        val serverId=if(client)peer else local
        val cn:ByteArray
        val sn:ByteArray
        if(client){
            sn=wire.read(32)
            cn=ByteArray(32).also(random::nextBytes)
        }else{
            sn=ByteArray(32).also(random::nextBytes)
            wire.write(sn)
            cn=wire.read(32)
        }
        val bound=transcript(clientId,serverId,cn,sn)
        val sessionKey=tag(key,byteArrayOf(0)+bound)
        try {
            val cProof=tag(sessionKey,byteArrayOf(1)+bound)
            val sProof=tag(sessionKey,byteArrayOf(2)+bound)
            if(client){
                wire.write(cn+cProof)
                require(MessageDigest.isEqual(sProof,wire.read(32))){"Peer authentication failed"}
            }else{
                require(MessageDigest.isEqual(cProof,wire.read(32))){"Peer authentication failed"}
                wire.write(sProof)
            }
            return Session(wire,sessionKey)
        }catch(e:Throwable){sessionKey.fill(0);throw e}
    }
    private suspend fun send(session:Session,step:Int):Boolean {
        val packet=store.prepareNext(envelope)
        session.send(step,packet?:ByteArray(0))
        val ack=session.receive(step+1)
        if(packet==null){require(ack.isEmpty());return false}
        require(ack.size==73)
        store.acknowledgeDelivery(envelope,ack)
        return true
    }
    private suspend fun receive(session:Session,step:Int):Boolean {
        val packet=session.receive(step)
        if(packet.isEmpty()){session.send(step+1,ByteArray(0));return false}
        session.send(step+1,store.receiveAndAcknowledge(envelope,packet))
        return true
    }
    private suspend fun exchange(socket:Socket,client:Boolean):Result {
        check(!closed)
        require(!store.syncStatus().revoked)
        val wire=Wire(socket,nanoTime)
        authenticate(wire,client).use{session->
            val sent:Boolean
            val received:Boolean
            if(client){
                sent=send(session,1)
                received=receive(session,3)
                socket.shutdownOutput()
                wire.eof()
            }else{
                received=receive(session,1)
                sent=send(session,3)
                wire.eof()
                socket.shutdownOutput()
            }
            return Result(sent,received)
        }
    }
    /** Own before locking/dispatcher handoff. Closing on cancellation wakes a blocked
     * socket read/write; committed durable updates retain their retry/ACK semantics. */
    private suspend fun <T> ownedSocket(socket: Socket, operation: suspend (Socket) -> T): T =
        socket.use { connected ->
            coroutineScope {
                val closer = launch(start = CoroutineStart.UNDISPATCHED) {
                    suspendCancellableCoroutine<Unit> { continuation ->
                        continuation.invokeOnCancellation { runCatching { connected.close() } }
                    }
                }
                try {
                    lock.withLock {
                        withContext(io) {
                            try {
                                operation(connected)
                            } catch (failure: java.io.IOException) {
                                // Closing a socket to interrupt blocking I/O can surface a
                                // SocketException. Preserve cancellation, not a child failure.
                                // Active operations still propagate real transport errors.
                                currentCoroutineContext().ensureActive()
                                throw failure
                            }
                        }
                    }
                } finally {
                    closer.cancel()
                }
            }
        }

    suspend fun initiate(endpoint:HouseholdTcpDelivery.Endpoint):Result=ownedSocket(Socket()) { socket ->
        socket.connect(InetSocketAddress(endpoint.address,endpoint.port),3000)
        exchange(socket,true)
    }
    /** Use an already-connected socket created by the exact NSD-authorized Network. */
    suspend fun initiate(socket:Socket):Result=ownedSocket(socket) {
        check(it.isConnected && !it.isClosed) { "NSD socket is not connected" }
        exchange(it,true)
    }
    suspend fun respond(socket:Socket):Result=ownedSocket(socket) {
        require(it.inetAddress.isLoopbackAddress||it.inetAddress.isSiteLocalAddress)
        exchange(it,false)
    }
    /** Call after operation completes. The owning composition root serializes
     * all delivery and revocation. No independent concurrent writer. */
    override fun close(){closed=true;key.fill(0);envelope.close()}
}
