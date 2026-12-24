package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdTcpDeliveryTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pair="00000000-0000-0000-0000-000000000005"
    private val key=HouseholdSyncKey(p,m)
    private val media=HouseholdMediaKey("local-document","a".repeat(64))
    private val wire=ByteArray(32){it.toByte()}
    private val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private suspend fun initialize(store:HouseholdPairedStore,local:String,remote:String) {
        val household=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        store.initialize(household,HouseholdPeerState(pair,local,remote,setOf(key),setOf(p)),listOf(HouseholdLocalBinding(key,local,media)))
    }
    private fun endpoints(block:suspend(HouseholdPairedStore,HouseholdPairedStore,HouseholdPeerEnvelope,HouseholdPeerEnvelope)->Unit)=runBlocking {
        val dir=Files.createTempDirectory("tcp-delivery").toFile()
        try {
            HouseholdPairedStore(File(dir,"a.enc"),ByteArray(32){(it+40).toByte()},pair).use{sa->
                HouseholdPairedStore(File(dir,"b.enc"),ByteArray(32){(it+80).toByte()},pair).use{sb->
                    initialize(sa,a,b);initialize(sb,b,a)
                    HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                        HouseholdPeerEnvelope(wire,pair,b,a).use{eb->block(sa,sb,ea,eb)}
                    }
                }
            }
        } finally {dir.deleteRecursively()}
    }
    @Test fun bidirectionalActualTcpPreservesIndependentUpdates()=endpoints{sa,sb,ea,eb->
        val da=HouseholdTcpDelivery(sa,ea);val db=HouseholdTcpDelivery(sb,eb)
        suspend fun send(from:HouseholdTcpDelivery,to:HouseholdTcpDelivery) = coroutineScope {
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val accepted=async(Dispatchers.IO){to.receiveOne(server.accept())}
                assertTrue(from.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)))
                accepted.await()
            }
        }
        repeat(2){send(da,db);send(db,da)}
        HouseholdProfileService(sa).recordPlayback(a,media,12345,false)
        HouseholdProfileService(sb).setFavorite(b,media,true)
        send(da,db);send(db,da)
        assertEquals(12345L,sa.read().viewing.single().positionMs)
        assertEquals(12345L,sb.read().viewing.single().positionMs)
        assertTrue(sa.read().viewing.single().favorite)
        assertTrue(sb.read().viewing.single().favorite)
        assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
    }
    @Test fun lostResponseRetriesExactCiphertextThroughTcp()=endpoints{sa,sb,ea,eb->
        val da=HouseholdTcpDelivery(sa,ea);val db=HouseholdTcpDelivery(sb,eb)
        val packet=requireNotNull(sa.prepareNext(ea))
        coroutineScope {
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val dropped=async(Dispatchers.IO){
                    server.accept().use{socket->
                        socket.soTimeout=5000
                        val input=java.io.DataInputStream(socket.getInputStream())
                        val n=input.readInt();require(n==packet.size)
                        val bytes=ByteArray(n);input.readFully(bytes)
                        assertContentEquals(packet,bytes)
                        assertEquals(-1,input.read())
                        sb.receiveAndAcknowledge(eb,bytes)
                        // Deliberately drop the response after durable receive.
                    }
                }
                assertFailsWith<IllegalArgumentException>{
                    da.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))
                }
                dropped.await()
            }
        }
        assertContentEquals(packet,sa.prepareNext(ea))
        coroutineScope {
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val accepted=async(Dispatchers.IO){db.receiveOne(server.accept())}
                assertTrue(da.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)))
                accepted.await()
            }
        }
        assertEquals(1,sa.pending().size)
        assertEquals(2,sb.pending().size)
    }
    @Test fun malformedFrameDoesNotMutateReceiver()=endpoints{sa,sb,ea,eb->
        val db=HouseholdTcpDelivery(sb,eb)
        val before=sb.read()
        for(length in listOf(-1,0,8222)){
            coroutineScope {
                ServerSocket(0,1,loop).use{server->
                    server.soTimeout=7000
                    val accepted=async(Dispatchers.IO){
                        assertFailsWith<IllegalArgumentException>{db.receiveOne(server.accept())}
                    }
                    Socket(loop,server.localPort).use{socket->
                        DataOutputStream(socket.getOutputStream()).apply{writeInt(length);flush()}
                        socket.shutdownOutput()
                    }
                    accepted.await()
                }
            }
        }
        assertEquals(before,sb.read())
        assertEquals(2,sb.pending().size)
    }
    @Test fun rejectsPublicMulticastDnsAndAmbiguousAddress() {
        for(host in listOf("8.8.8.8","224.0.0.1","localhost","192.168.01.1","127.0.0.2","0.0.0.0","192.168.1.256"))
            assertFailsWith<IllegalArgumentException>{HouseholdTcpDelivery.Endpoint.privateIpv4(host,5000)}
        assertFailsWith<IllegalArgumentException>{HouseholdTcpDelivery.Endpoint.privateIpv4("192.168.1.1",80)}
        HouseholdTcpDelivery.Endpoint.privateIpv4("192.168.1.1",5000)
    }
}
