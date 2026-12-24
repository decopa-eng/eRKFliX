package dev.jdtech.jellyfin.application.profiles.service

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** One bounded authenticated delivery per connection. No discovery, listener
 * activation, DNS or plaintext fallback. Endpoint must be explicitly approved.
 * The owner of a future listener is responsible for bind scope, concurrency,
 * connection rate limits, lifecycle, user consent and cancellation.
 */
class HouseholdTcpDelivery(private val store: HouseholdPairedStore,
    private val envelope: HouseholdPeerEnvelope,
    private val io:CoroutineDispatcher=Dispatchers.IO,
    private val nanoTime:()->Long=System::nanoTime) {
    private val senderLock=kotlinx.coroutines.sync.Mutex()

    /** Numeric, explicitly selected RFC1918 IPv4 or loopback test endpoint only.
     * Private addressing is not authentication: wire envelope/ACK remains required. */
    class Endpoint private constructor(internal val address: InetAddress,internal val port:Int) {
        companion object {
            fun privateIpv4(host:String,port:Int):Endpoint {
                require(port in 1024..65535)
                val parts=host.split('.')
                require(parts.size==4 && parts.all{it.matches(Regex("0|[1-9][0-9]{0,2}"))})
                val values=parts.map{it.toInt()}
                require(values.all{it in 0..255})
                require(values[0]==10 || (values[0]==172 && values[1] in 16..31) ||
                    (values[0]==192 && values[1]==168) || values==listOf(127,0,0,1))
                return Endpoint(InetAddress.getByAddress(values.map{it.toByte()}.toByteArray()),port)
            }
        }
    }

    /** Returns false only for an empty queue. A missing/invalid ACK leaves head
     * durably prepared for identical retransmission. Never loops indefinitely. */
    suspend fun deliverOne(endpoint:Endpoint):Boolean {
        senderLock.lock()
        try {
            val packet=store.prepareNext(envelope) ?: return false
            val ack=withContext(io){
                Socket().use{socket->
                    socket.connect(InetSocketAddress(endpoint.address,endpoint.port),CONNECT_MS)
                    socket.soTimeout=IO_MS
                    val out=DataOutputStream(socket.getOutputStream())
                    write(out,packet,MIN_PACKET,MAX_PACKET)
                    socket.shutdownOutput()
                    readFrame(socket,ACK_SIZE,ACK_SIZE)
                }
            }
            store.acknowledgeDelivery(envelope,ack)
            return true
        } finally {senderLock.unlock()}
    }

    /** Owns and closes the accepted socket. Read exactly one bounded frame and EOF.
     * Authentication, scope and committed store acceptance precede any response.
     * No sensitive error body is sent. Caller handles exceptions privately. */
    suspend fun receiveOne(socket:Socket):Unit=withContext(io){
        socket.use{
            require(it.inetAddress.isLoopbackAddress || it.inetAddress.isSiteLocalAddress)
            it.soTimeout=IO_MS
            val packet=readFrame(it,MIN_PACKET,MAX_PACKET)
            val ack=store.receiveAndAcknowledge(envelope,packet)
            write(DataOutputStream(it.getOutputStream()),ack,ACK_SIZE,ACK_SIZE)
            it.shutdownOutput()
        }
    }

    private fun write(out:DataOutputStream,bytes:ByteArray,min:Int,max:Int) {
        require(bytes.size in min..max)
        out.writeInt(bytes.size);out.write(bytes);out.flush()
    }
    /** Deadline covers slow fragmented reads as well as idle reads. */
    private fun readFrame(socket:Socket,min:Int,max:Int):ByteArray {
        val input=DataInputStream(socket.getInputStream())
        val deadline=nanoTime()+IO_MS*1_000_000L
        fun remaining() {
            val nanos=deadline-nanoTime()
            if(nanos<=0)throw SocketTimeoutException("Delivery frame deadline")
            socket.soTimeout=(nanos/1_000_000L).coerceIn(1,IO_MS.toLong()).toInt()
        }
        val header=ByteArray(4)
        fun readExact(bytes:ByteArray) {
            var offset=0
            while(offset<bytes.size) {
                remaining()
                val n=input.read(bytes,offset,bytes.size-offset)
                require(n>0){"Truncated delivery frame"}
                offset+=n
            }
        }
        readExact(header)
        val size=java.nio.ByteBuffer.wrap(header).int
        require(size in min..max){"Invalid delivery frame length"}
        val frame=ByteArray(size)
        readExact(frame)
        remaining()
        require(input.read()==-1){"Unexpected trailing delivery data"}
        return frame
    }

    companion object {
        private const val CONNECT_MS=3000
        private const val IO_MS=5000
        private const val MIN_PACKET=30
        private const val MAX_PACKET=8221
        private const val ACK_SIZE=73
    }
}
