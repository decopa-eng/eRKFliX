package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.device.HouseholdAndroidKeyVault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls
import dev.jdtech.jellyfin.application.profiles.service.*
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HouseholdPairingControllerInstrumentedTest {
    @Test fun actualOfferAndExplicitJoinAgainstIndependentPeer()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.noBackupFilesDir,"ci-controller-"+UUID.randomUUID())
        val local=UUID.randomUUID().toString()
        val media=HouseholdMediaKey("local-document","a".repeat(64))
        val state=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media,positionMs=12345)))
        val store=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
        val controls=HouseholdPairingController(store)
        val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        var pair:String?=null
        try {
            store.update{state}
            val port=ServerSocket(0,1,loop).use{it.localPort}
            controls.offer(local,media,"127.0.0.1",port).use{offer->
                // Independently decode the documented fixed-width invitation.
                val bytes=Base64.getUrlDecoder().decode(offer.code)
                assertEquals(127,bytes.size)
                val b=ByteBuffer.wrap(bytes)
                assertEquals(1,b.get().toInt())
                assertEquals(127,b.get().toInt() and 255)
                repeat(2){assertEquals(0,b.get().toInt())}
                assertEquals(1,b.get().toInt())
                assertEquals(port,b.short.toInt() and 65535)
                val expiry=b.long
                fun uuid()=UUID(b.long,b.long).toString()
                val pairing=uuid();pair=pairing
                val issuer=uuid();val joiner=uuid()
                val key=HouseholdSyncKey(uuid(),uuid())
                val secret=ByteArray(32).also{b.get(it)}
                bytes.fill(0)
                try {
                    val receiving=async{offer.awaitConfirmed()}
                    val wire=withContext(Dispatchers.IO){
                        HouseholdEnrollmentTcp.join(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",port),
                            HouseholdEnrollmentFlow.joiner(secret,pairing,joiner,issuer,setOf(key),expiry),true)
                    }
                    try {
                        receiving.await()
                        assertEquals(HouseholdPairingControls.State.ACTIVE,controls.status().state)
                        assertEquals(2,controls.status().pending)
                        assertEquals(state,store.read())
                        val vault=HouseholdAndroidKeyVault(context)
                        vault.open(pairing,issuer,joiner).use{assertArrayEquals(wire,it.wire)}
                        val remoteId=UUID.randomUUID().toString()
                        val remoteMedia=HouseholdMediaKey("local-document","b".repeat(64))
                        val remoteState=HouseholdProfiles(profiles=listOf(HouseholdProfile(remoteId,"Peer")),activeId=remoteId,
                            viewing=listOf(HouseholdViewingState(remoteId,remoteMedia,positionMs=12345)))
                        HouseholdPairedStore(File(root,"ci-remote.enc"),ByteArray(32){(it+64).toByte()},pairing).use{remote->
                            remote.initialize(remoteState,HouseholdPeerState(pairing,joiner,issuer,setOf(key),setOf(key.profileId)),
                                listOf(HouseholdLocalBinding(key,remoteId,remoteMedia)))
                            HouseholdPeerEnvelope(wire,pairing,joiner,issuer).use{env->
                                val delivery=HouseholdTcpDelivery(remote,env)
                                coroutineScope {
                                    ServerSocket(0,2,loop).use{server->
                                        server.soTimeout=7000
                                        val receive=async(Dispatchers.IO){repeat(2){delivery.receiveOne(server.accept())}}
                                        assertEquals(2,controls.sendPending("127.0.0.1",server.localPort))
                                        receive.await()
                                    }
                                }
                                assertEquals(0,controls.status().pending)
                                assertEquals(12345L,remote.read().viewing.single().positionMs)
                                val listenPort=ServerSocket(0,1,loop).use{it.localPort}
                                coroutineScope {
                                    val receive=async{controls.receivePending("127.0.0.1",listenPort)}
                                    // Wait for the listener without connecting an unauthenticated probe.
                                    delay(500)
                                    val endpoint=HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",listenPort)
                                    repeat(2){assertTrue(delivery.deliverOne(endpoint))}
                                    assertEquals(2,receive.await())
                                }
                                assertTrue(remote.pending().isEmpty())
                                assertEquals(12345L,store.read().viewing.single().positionMs)
                                // Exercise the actual application-level Sync now operation. Each
                                // connection sends one durable update per direction; the controller
                                // opens further authenticated rounds until both queues are empty.
                                HouseholdProfileService(store).recordPlayback(local,media,42000,false)
                                HouseholdProfileService(remote).recordPlayback(remoteId,remoteMedia,51000,false)
                                HouseholdDuplexDelivery(remote,wire,pairing,joiner,issuer).use{duplex->
                                    ServerSocket(0,4,loop).use{server->
                                        server.soTimeout=5000
                                        val peer=async(Dispatchers.IO){
                                            var sent=0;var received=0
                                            repeat(32){
                                                val socket=try{server.accept()}catch(_:java.net.SocketTimeoutException){return@async sent to received}
                                                val round=duplex.respond(socket)
                                                if(round.sent)sent++
                                                if(round.received)received++
                                                if(!round.sent&&!round.received)return@async sent to received
                                            }
                                            sent to received
                                        }
                                        val localResult=controls.sync("127.0.0.1",server.localPort)
                                        val peerResult=peer.await()
                                        assertTrue(localResult.sent>=1&&localResult.received>=1)
                                        assertTrue(peerResult.first>=1&&peerResult.second>=1)
                                    }
                                }
                                // Equal Lamport counters are resolved by the stable device-ID tie-break,
                                // never by comparing media position values. Both peers must converge.
                                val convergedPosition=store.read().viewing.single().positionMs
                                assertTrue(convergedPosition==42000L || convergedPosition==51000L)
                                assertEquals(convergedPosition,remote.read().viewing.single().positionMs)
                                assertEquals(0,controls.status().pending)
                                assertTrue(remote.pending().isEmpty())
                                HouseholdProfileService(store).recordPlayback(local,media,32100,false)
                                HouseholdProfileService(remote).setFavorite(remoteId,remoteMedia,true)
                                coroutineScope {
                                    ServerSocket(0,1,loop).use{server->
                                        server.soTimeout=7000
                                        val receive=async(Dispatchers.IO){delivery.receiveOne(server.accept())}
                                        assertEquals(1,controls.sendPending("127.0.0.1",server.localPort))
                                        receive.await()
                                    }
                                }
                                assertEquals(32100L,remote.read().viewing.single().positionMs)
                                val secondPort=ServerSocket(0,1,loop).use{it.localPort}
                                coroutineScope {
                                    val receive=async{controls.receivePending("127.0.0.1",secondPort)}
                                    delay(500)
                                    assertTrue(delivery.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",secondPort)))
                                    assertEquals(1,receive.await())
                                }
                                assertTrue(store.read().viewing.single().favorite)
                                assertTrue(remote.read().viewing.single().favorite)
                                assertEquals(0,controls.status().pending)
                                assertTrue(remote.pending().isEmpty())
                                // The NSD adapter receives the real ephemeral port rather than a guessed/free port.
                                HouseholdDuplexDelivery(remote,wire,pairing,joiner,issuer).use { duplex ->
                                    coroutineScope {
                                        val announced=CompletableDeferred<Int>()
                                        val accepting=async { controls.acceptDiscoveredSync("127.0.0.1") { announced.complete(it) } }
                                        val boundPort=withTimeout(5000) { announced.await() }
                                        assertTrue(HouseholdNsdContract.isValidPort(boundPort))
                                        val empty=duplex.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",boundPort))
                                        assertEquals(HouseholdDuplexDelivery.Result(false,false),empty)
                                        assertEquals(HouseholdPairingControls.ExchangeResult(0,0),accepting.await())
                                    }
                                }
                            }
                        }
                        controls.revoke()
                        assertEquals(HouseholdPairingControls.State.REVOKED,controls.status().state)
                        assertEquals(state.copy(viewing=listOf(state.viewing.single().copy(positionMs=32100,favorite=true))),store.read())
                    }finally{wire.fill(0)}
                }finally{secret.fill(0)}
            }
        }finally{
            pair?.let{
                val vault=HouseholdAndroidKeyVault(context);vault.destroyRevoked(it)
                val alias="erkvision.household.wrap.v2.disk."+it
                val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
                if(ks.containsAlias(alias))ks.deleteEntry(alias)
                File(context.noBackupFilesDir,"household-pair-keys/"+alias+".enc").delete()
            }
            root.deleteRecursively()
        }
    }
}
