package dev.jdtech.jellyfin.application.profiles.service

import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * One explicitly approved, short-lived enrollment connection. Only fixed-length
 * challenges and proofs cross the socket; the high-entropy invite stays OOB.
 * Neither endpoint activates storage here. Both callers must stage the key
 * until their local confirmed activation transaction, with explicit recovery
 * for interruption between the two commits. No automatic listener/discovery.
 */
object HouseholdEnrollmentTcp {
    private const val TIMEOUT_MS=10000
    private fun finalProof(key:ByteArray,issuerChallenge:ByteArray,joinerChallenge:ByteArray):ByteArray {
        val mac=Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key,"HmacSHA256"))
        return mac.doFinal("eRKVision/enrollment-tcp-confirmed/v1".encodeToByteArray()+issuerChallenge+joinerChallenge)
    }

    private class Exchange(private val socket:Socket,private val nanoTime:()->Long) {
        private val start=nanoTime()
        private val input=socket.getInputStream()
        private val output=socket.getOutputStream()
        private fun remaining() {
            val left=TIMEOUT_MS*1_000_000L-(nanoTime()-start)
            if(left<=0)throw SocketTimeoutException("Enrollment deadline")
            socket.soTimeout=(left/1_000_000L).coerceIn(1,TIMEOUT_MS.toLong()).toInt()
        }
        private fun exact(size:Int):ByteArray {
            val data=ByteArray(size)
            var offset=0
            while(offset<size) {
                remaining()
                val n=input.read(data,offset,size-offset)
                require(n>0){"Truncated enrollment frame"}
                offset+=n
            }
            return data
        }
        fun read(type:Int,size:Int):ByteArray {
            require(size==32 || size==64)
            require(exact(2).contentEquals(byteArrayOf(1,type.toByte()))){"Unexpected enrollment frame"}
            return exact(size)
        }
        fun send(type:Int,body:ByteArray) {
            require(body.size==32 || body.size==64)
            remaining()
            output.write(byteArrayOf(1,type.toByte())+body)
            output.flush()
        }
        fun requireEof() {remaining();require(input.read()==-1){"Trailing enrollment data"}}
    }

    /** Owns the accepted socket and consumes/closes the one-shot issuer session,
     * even on failure. Caller binds only an explicitly approved local interface.
     * Blocking IO: run off the UI thread. */
    fun issue(socket:Socket,issuer:HouseholdEnrollmentFlow.Issuer,approved:Boolean,nanoTime:()->Long=HouseholdClocks().nanoTime):ByteArray =
        issuer.use{session->socket.use{connection->
            require(approved && (connection.inetAddress.isLoopbackAddress || connection.inetAddress.isSiteLocalAddress))
            val x=Exchange(connection,nanoTime)
            val challenge=session.challenge()
            x.send(1,challenge)
            val data=x.read(2,64)
            val response=HouseholdEnrollmentFlow.Response(data.copyOfRange(0,32),data.copyOfRange(32,64))
            val finish=session.accept(response,true)
            x.send(3,finish.proof)
            val receipt=x.read(4,32)
            x.requireEof()
            val key=session.confirm(HouseholdEnrollmentFlow.Confirmation(receipt),true)
            try {
                x.send(5,finalProof(key,challenge,response.challenge))
                connection.shutdownOutput()
                key
            }catch(e:Throwable){key.fill(0);throw e}
        }}

    /** Joiner receives final issuer key-possession proof before releasing key.
     * Both ends need a durable activation receipt in a future controller;
     * network confirmation alone is not a committed pairing. */
    fun join(endpoint:HouseholdTcpDelivery.Endpoint,joiner:HouseholdEnrollmentFlow.Joiner,approved:Boolean,nanoTime:()->Long=HouseholdClocks().nanoTime):ByteArray =
        joiner.use{session->Socket().use{connection->
            require(approved)
            connection.connect(InetSocketAddress(endpoint.address,endpoint.port),3000)
            val x=Exchange(connection,nanoTime)
            val challenge=x.read(1,32)
            val response=session.respond(challenge,true)
            x.send(2,response.challenge+response.proof)
            val finish=HouseholdEnrollmentFlow.Finish(x.read(3,32))
            session.finish(finish,true).use{result->
                x.send(4,result.confirmation.receipt)
                connection.shutdownOutput()
                require(MessageDigest.isEqual(finalProof(result.wire,challenge,response.challenge),x.read(5,32))){"Invalid issuer confirmation"}
                x.requireEof()
                result.wire.copyOf()
            }
        }}
}
