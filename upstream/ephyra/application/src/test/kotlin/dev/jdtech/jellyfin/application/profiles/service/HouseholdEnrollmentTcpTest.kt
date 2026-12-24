package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdSyncKey
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdEnrollmentTcpTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pair="00000000-0000-0000-0000-000000000005"
    private val scope=setOf(HouseholdSyncKey(p,m))
    private val secret=ByteArray(32){it.toByte()}
    private val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private val expiry=System.currentTimeMillis()+120000
    private fun issuer()=HouseholdEnrollmentFlow.issuer(secret,pair,a,b,scope,expiry)
    private fun joiner(key:ByteArray=secret)=HouseholdEnrollmentFlow.joiner(key,pair,b,a,scope,expiry)
    private fun endpoint(server:ServerSocket)=HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)
    private fun rejects(block:()->Unit) {
        var rejected=false
        try{block()}catch(_:Exception){rejected=true}
        assertTrue(rejected)
    }
    @Test fun actualNetworkMutualConfirmationDerivesEqualKey() {
        val pool=Executors.newSingleThreadExecutor()
        try{ServerSocket(0,1,loop).use{server->
            server.soTimeout=5000
            val result=pool.submit<ByteArray>{HouseholdEnrollmentTcp.issue(server.accept(),issuer(),true)}
            val joined=HouseholdEnrollmentTcp.join(endpoint(server),joiner(),true)
            val issued=result.get(12,TimeUnit.SECONDS)
            try{assertContentEquals(issued,joined);assertFalse(joined.contentEquals(secret))}
            finally{issued.fill(0);joined.fill(0)}
        }}finally{pool.shutdownNow()}
    }
    @Test fun wrongSecretCannotReleaseEitherKey() {
        val pool=Executors.newSingleThreadExecutor()
        try{ServerSocket(0,1,loop).use{server->
            server.soTimeout=5000
            val rejected=pool.submit<Unit>{rejects{HouseholdEnrollmentTcp.issue(server.accept(),issuer(),true).fill(0)}}
            rejects{HouseholdEnrollmentTcp.join(endpoint(server),joiner(ByteArray(32){99}),true).fill(0)}
            rejected.get(12,TimeUnit.SECONDS)
        }}finally{pool.shutdownNow()}
    }
    @Test fun malformedResponseClosesSession() {
        val pool=Executors.newSingleThreadExecutor()
        try{ServerSocket(0,1,loop).use{server->
            server.soTimeout=5000
            val session=issuer()
            val rejected=pool.submit<Unit>{rejects{HouseholdEnrollmentTcp.issue(server.accept(),session,true).fill(0)}}
            Socket(loop,server.localPort).use{socket->
                socket.soTimeout=5000
                val input=java.io.DataInputStream(socket.getInputStream())
                val frame=ByteArray(34)
                input.readFully(frame)
                assertEquals(1,frame[0].toInt())
                socket.getOutputStream().write(byteArrayOf(1,99))
                socket.shutdownOutput()
            }
            rejected.get(12,TimeUnit.SECONDS)
            assertFailsWith<IllegalStateException>{session.challenge()}
        }}finally{pool.shutdownNow()}
    }
}
