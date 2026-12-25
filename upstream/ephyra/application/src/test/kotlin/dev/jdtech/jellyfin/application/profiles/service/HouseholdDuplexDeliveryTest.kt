package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.port.HouseholdKeyVault
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlin.test.*
import org.junit.jupiter.api.Test

private class DuplexLegacyStore(initial:HouseholdProfiles):HouseholdProfileStore {
    private var state=initial
    override suspend fun read()=state
    override suspend fun update(transform:(HouseholdProfiles)->HouseholdProfiles):HouseholdProfiles {
        state=transform(state);return state
    }
}
private class DuplexTestVault:HouseholdKeyVault {
    private val wire=mutableMapOf<String,ByteArray>()
    private val disk=mutableMapOf<String,ByteArray>()
    override fun create(pairing:String,local:String,peer:String,wire:ByteArray) {
        check(pairing !in this.wire)
        this.wire[pairing]=wire.copyOf()
        this.disk[pairing]=ByteArray(32){(it+29).toByte()}
    }
    override fun openWire(pairing:String,local:String,peer:String)=wire[pairing]?.copyOf()?:error("wire key unavailable")
    override fun openDisk(pairing:String,local:String,peer:String)=disk[pairing]?.copyOf()?:error("disk key unavailable")
    override fun destroyRevoked(pairing:String){wire.remove(pairing)?.fill(0)}
}
class HouseholdDuplexDeliveryTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val pair="00000000-0000-0000-0000-000000000003"
    private val key=HouseholdSyncKey("00000000-0000-0000-0000-000000000004","00000000-0000-0000-0000-000000000005")
    private val ma=HouseholdMediaKey("local-document","a".repeat(64))
    private val mb=HouseholdMediaKey("local-document","b".repeat(64))
    private val secret=ByteArray(32){it.toByte()}
    private val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private suspend fun init(store:HouseholdPairedStore,local:String,peer:String,media:HouseholdMediaKey) {
        val state=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        store.initialize(state,HouseholdPeerState(pair,local,peer,setOf(key),setOf(key.profileId)),
            listOf(HouseholdLocalBinding(key,local,media)))
    }
    private fun fixture(block:suspend(HouseholdPairedStore,HouseholdPairedStore)->Unit)=runBlocking {
        val dir=Files.createTempDirectory("household-duplex").toFile()
        try {
            HouseholdPairedStore(File(dir,"a.enc"),ByteArray(32){(it+32).toByte()},pair).use{sa->
                HouseholdPairedStore(File(dir,"b.enc"),ByteArray(32){(it+64).toByte()},pair).use{sb->
                    init(sa,a,b,ma);init(sb,b,a,mb);block(sa,sb)
                }
            }
        }finally{dir.deleteRecursively()}
    }
    private suspend fun round(da:HouseholdDuplexDelivery,db:HouseholdDuplexDelivery)=coroutineScope {
        ServerSocket(0,1,loop).use{server->
            server.soTimeout=7000
            val response=async(Dispatchers.IO){db.respond(server.accept())}
            val request=da.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))
            request to response.await()
        }
    }
    @Test fun actualOneConnectionCarriesBothIndependentUpdates()=fixture{sa,sb->
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                repeat(2){val result=round(da,db);assertTrue(result.first.sent&&result.first.received&&result.second.sent&&result.second.received)}
                HouseholdProfileService(sa).recordPlayback(a,ma,32100,false)
                HouseholdProfileService(sb).setFavorite(b,mb,true)
                assertEquals(HouseholdDuplexDelivery.Result(true,true),round(da,db).first)
                assertEquals(32100L,sb.read().viewing.single().positionMs)
                assertTrue(sa.read().viewing.single().favorite)
                assertEquals(ma,sa.read().viewing.single().media)
                assertEquals(mb,sb.read().viewing.single().media)
                assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
                val empty=round(da,db)
                assertEquals(HouseholdDuplexDelivery.Result(false,false),empty.first)
                assertEquals(empty.first,empty.second)
            }
        }
    }
    @Test fun oneEmptyQueueDoesNotPreventOppositeDirectionDelivery()=fixture{sa,sb->
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                repeat(2){round(da,db)}
                HouseholdProfileService(sb).recordPlayback(b,mb,15000,false)
                val result=round(da,db)
                assertEquals(HouseholdDuplexDelivery.Result(false,true),result.first)
                assertEquals(HouseholdDuplexDelivery.Result(true,false),result.second)
                assertEquals(15000L,sa.read().viewing.single().positionMs)
            }
        }
    }
    @Test fun wrongSecretDoesNotPrepareOrConsumeAnyQueueHead()=fixture{sa,sb->
        val beforeA=sa.read();val beforeB=sb.read()
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,ByteArray(32){99},pair,b,a).use{db->
                supervisorScope {
                    ServerSocket(0,1,loop).use{server->
                        server.soTimeout=7000
                        val response=async(Dispatchers.IO){runCatching{db.respond(server.accept())}}
                        val request=runCatching{da.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))}
                        assertTrue(request.isFailure&&response.await().isFailure)
                    }
                }
            }
        }
        assertEquals(beforeA,sa.read());assertEquals(beforeB,sb.read())
        assertEquals(2,sa.pending().size);assertEquals(2,sb.pending().size)
    }
    @Test fun lostPriorAckIsSafelyRetriedInDuplexRound()=fixture{sa,sb->
        HouseholdPeerEnvelope(secret,pair,a,b).use{ea->
            HouseholdPeerEnvelope(secret,pair,b,a).use{eb->
                val prepared=requireNotNull(sa.prepareNext(ea))
                sb.receiveAndAcknowledge(eb,prepared)
                // Deliberately do not acknowledge sender. Exact packet remains durable.
                assertContentEquals(prepared,sa.prepareNext(ea))
            }
        }
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use{da->
            HouseholdDuplexDelivery(sb,secret,pair,b,a).use{db->
                assertEquals(HouseholdDuplexDelivery.Result(true,true),round(da,db).first)
                assertEquals(1,sa.pending().size)
                assertEquals(1,sb.pending().size)
                round(da,db)
                assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
            }
        }
    }

    @Test fun migratedApplicationStoreOwnsAndRevokesDuplexTransport():Unit=runBlocking {
        val dir=Files.createTempDirectory("household-migrated-duplex").toFile()
        try {
            val stateA=HouseholdProfiles(profiles=listOf(HouseholdProfile(a,"A")),activeId=a,
                viewing=listOf(HouseholdViewingState(a,ma)))
            val stateB=HouseholdProfiles(profiles=listOf(HouseholdProfile(b,"B")),activeId=b,
                viewing=listOf(HouseholdViewingState(b,mb)))
            val va=DuplexTestVault();val vb=DuplexTestVault()
            val sa=HouseholdMigratingStore(DuplexLegacyStore(stateA),{va},File(dir,"a"))
            val sb=HouseholdMigratingStore(DuplexLegacyStore(stateB),{vb},File(dir,"b"))
            sa.activateConfirmed(HouseholdPeerState(pair,a,b,setOf(key),setOf(key.profileId)),
                listOf(HouseholdLocalBinding(key,a,ma)),secret,true)
            sb.activateConfirmed(HouseholdPeerState(pair,b,a,setOf(key),setOf(key.profileId)),
                listOf(HouseholdLocalBinding(key,b,mb)),secret,true)
            assertEquals(HouseholdAutoSyncRole.Role.INITIATOR,sa.automaticRole())
            assertEquals(HouseholdAutoSyncRole.Role.ACCEPTOR,sb.automaticRole())
            // Initial enrollment deliberately queues one seed snapshot on each peer.
            // Complete that authenticated round before testing independent local mutations.
            // Seed contains both viewing and profile-presentation records, so
            // drain the full ordered outbox over separate authenticated sessions.
            repeat(2) {
                ServerSocket(0,1,loop).use{seedServer->
                    seedServer.soTimeout=7000
                    val seedReceiver=async(Dispatchers.IO){sb.respondDuplex(seedServer.accept())}
                    val seedSender=sa.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",seedServer.localPort))
                    assertEquals(HouseholdDuplexDelivery.Result(true,true),seedSender)
                    assertEquals(HouseholdDuplexDelivery.Result(true,true),seedReceiver.await())
                }
            }
            assertEquals(0,sa.syncStatus().pendingCount)
            assertEquals(0,sb.syncStatus().pendingCount)
            HouseholdProfileService(sa).recordPlayback(a,ma,43210,false)
            HouseholdProfileService(sb).setFavorite(b,mb,true)
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val receiver=async(Dispatchers.IO){sb.respondDuplex(server.accept())}
                val sender=sa.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))
                val accepted=receiver.await()
                assertEquals(HouseholdDuplexDelivery.Result(true,true),sender)
                assertEquals(HouseholdDuplexDelivery.Result(true,true),accepted)
            }
            assertEquals(43210L,sb.read().viewing.single().positionMs)
            assertTrue(sa.read().viewing.single().favorite)
            assertEquals(0,sa.syncStatus().pendingCount)
            assertEquals(0,sb.syncStatus().pendingCount)
            // Real OS-assigned listener port is announced only after bind; authenticated empty round closes it.
            coroutineScope {
                val announced=CompletableDeferred<Int>()
                val receiver=async { HouseholdPairingController(sa).acceptDiscoveredSync("127.0.0.1") { announced.complete(it) } }
                val boundPort=withTimeout(5000) { announced.await() }
                assertTrue(HouseholdNsdContract.isValidPort(boundPort))
                val empty=sb.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",boundPort))
                assertEquals(HouseholdDuplexDelivery.Result(false,false),empty)
                assertEquals(dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls.ExchangeResult(0,0),receiver.await())
            }
            // Exercise the actual coordinator over a fresh listener using a process-local discovery fake.
            HouseholdProfileService(sa).recordPlayback(a,ma,54321,false)
            coroutineScope {
                val announced=CompletableDeferred<Int>()
                val accepting=async { HouseholdPairingController(sb).acceptDiscoveredSync("127.0.0.1") { announced.complete(it) } }
                val boundPort=withTimeout(5000) { announced.await() }
                var stopped=0
                val discovery=object:dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery {
                    override val automaticEnabled=kotlinx.coroutines.flow.MutableStateFlow(true)
                    override fun setAutomaticEnabled(enabled:Boolean){automaticEnabled.value=enabled}
                    override fun hasLocalNetworkPermission()=true
                    override fun localIpv4()="127.0.0.1"
                    override suspend fun advertise(port:Int,expectedLocalIpv4:String):Unit=error("initiator must not advertise")
                    override suspend fun discover():dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer?=error("automatic picker prohibited")
                    override suspend fun discoverApproved()=dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer("test","test","127.0.0.1",boundPort)
                    override suspend fun openSocket(peer:dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer)=withContext(Dispatchers.IO){
                        java.net.Socket(loop,peer.port)
                    }
                    override fun stopAdvertising()=Unit
                    override fun stopDiscovery(){stopped++}
                }
                val result=HouseholdForegroundSync(HouseholdPairingController(sa),discovery).runWindow()
                assertEquals(dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls.ExchangeResult(1,0),result)
                assertEquals(dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls.ExchangeResult(0,1),accepting.await())
                assertEquals(54321L,sb.read().viewing.single().positionMs)
                assertEquals(1,stopped)
            }
            sa.revokeNetwork(true)
            assertFails { sa.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",4444)) }
            assertEquals(54321L,sa.read().viewing.single().positionMs)
            // Revocation disables network only; already-synchronized local state remains.
            assertTrue(sa.read().viewing.single().favorite)
            assertNull(sa.automaticRole())
            val oldArchive=File(dir,"a/paired-"+pair+".enc")
            val oldBytes=oldArchive.readBytes()
            val replacement="00000000-0000-0000-0000-000000000006"
            val newLedger=HouseholdPeerState(replacement,a,b,setOf(key),setOf(key.profileId))
            val beforeRepair=sa.read()
            assertFails { sa.activateConfirmed(newLedger,listOf(HouseholdLocalBinding(key,a,ma)),secret,false) }
            assertEquals(beforeRepair,sa.read())
            sa.activateConfirmed(newLedger,listOf(HouseholdLocalBinding(key,a,ma)),secret,true)
            assertEquals(beforeRepair,sa.read())
            assertContentEquals(oldBytes,oldArchive.readBytes())
            assertFails { va.openWire(pair,a,b) }
            assertEquals(2,sa.syncStatus().pendingCount)
            val reopened=HouseholdMigratingStore(DuplexLegacyStore(stateA),{va},File(dir,"a"))
            assertEquals(beforeRepair,reopened.read())
            assertEquals(HouseholdMigratingStore.PairingState.ACTIVE,reopened.syncStatus().state)
            assertFails { reopened.activateConfirmed(newLedger,listOf(HouseholdLocalBinding(key,a,ma)),secret,true) }
            Unit
        } finally {dir.deleteRecursively()}
    }

    @Test fun migratingStoreSignalsOnlySuccessfulLocalProfileWrites()=runBlocking {
        val dir=Files.createTempDirectory("household-change-signal").toFile()
        try {
            val initial=HouseholdProfiles(
                profiles=listOf(HouseholdProfile(a,"Local")),
                activeId=a,
                viewing=listOf(HouseholdViewingState(a,ma))
            )
            val store=HouseholdMigratingStore(DuplexLegacyStore(initial),{DuplexTestVault()},File(dir,"root"))
            assertEquals(0L,store.localChangeGeneration.value)
            store.read()
            assertEquals(0L,store.localChangeGeneration.value)
            val renamed=store.update { state ->
                state.copy(profiles=state.profiles.map { if(it.id==a) it.copy(name="Renamed") else it })
            }
            assertEquals("Renamed",renamed.profiles.single().name)
            assertEquals(1L,store.localChangeGeneration.value)
            assertFails { runBlocking { store.update { error("simulated write rejection") } } }
            assertEquals(1L,store.localChangeGeneration.value)
            store.update { it }
            assertEquals(2L,store.localChangeGeneration.value)
        } finally { dir.deleteRecursively() }
    }

    @Test fun automaticRoleElectionIsSymmetricDeterministicAndRejectsInvalidPeers() {
        val low = "00000000-0000-0000-0000-000000000001"
        val high = "00000000-0000-0000-0000-000000000002"
        assertEquals(HouseholdAutoSyncRole.Role.INITIATOR, HouseholdAutoSyncRole.forPeers(low, high))
        assertEquals(HouseholdAutoSyncRole.Role.ACCEPTOR, HouseholdAutoSyncRole.forPeers(high, low))
        assertEquals(
            HouseholdAutoSyncRole.forPeers(low, high),
            HouseholdAutoSyncRole.forPeers(low, high),
        )
        assertFailsWith<IllegalArgumentException> {
            HouseholdAutoSyncRole.forPeers(low, low)
        }
        assertFailsWith<IllegalArgumentException> {
            HouseholdAutoSyncRole.forPeers("not-a-device-id", high)
        }
        assertFailsWith<IllegalArgumentException> {
            HouseholdAutoSyncRole.forPeers(low, "00000000-0000-0000-0000-0000000000002")
        }
    }

    @Test fun foregroundSyncRespectsDisabledAndUnpairedStateWithoutDiscovery()=runBlocking {
        val dir=Files.createTempDirectory("household-foreground-disabled").toFile()
        try {
            val state=HouseholdProfiles(profiles=listOf(HouseholdProfile(a,"A")),activeId=a)
            val store=HouseholdMigratingStore(DuplexLegacyStore(state),{DuplexTestVault()},dir)
            val enabled=kotlinx.coroutines.flow.MutableStateFlow(false)
            val discovery=object:dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery {
                override val automaticEnabled=enabled
                override fun setAutomaticEnabled(enabledValue:Boolean){enabled.value=enabledValue}
                override fun hasLocalNetworkPermission()=error("unexpected permission check")
                override fun localIpv4():String=error("unexpected address")
                override suspend fun advertise(port:Int,expectedLocalIpv4:String):Unit=error("unexpected advertise")
                override suspend fun discover():dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer?=error("unexpected picker")
                override suspend fun discoverApproved():dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer?=error("unexpected discovery")
                override suspend fun openSocket(peer:dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery.Peer):java.net.Socket=error("unexpected socket")
                override fun stopAdvertising()=Unit
                override fun stopDiscovery()=Unit
            }
            val coordinator=HouseholdForegroundSync(HouseholdPairingController(store),discovery)
            assertNull(coordinator.runWindow())
            discovery.setAutomaticEnabled(true)
            assertNull(coordinator.runWindow())
        }finally{dir.deleteRecursively()}
    }

    @Test fun cancelledDuplexReadClosesSocketWithoutConsumingPendingUpdates()=fixture{sa,sb->
        HouseholdDuplexDelivery(sa,secret,pair,a,b).use { da ->
            coroutineScope {
                ServerSocket(0,1,loop).use { server ->
                    server.soTimeout=5000
                    val sending=async { da.initiate(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)) }
                    withContext(Dispatchers.IO){server.accept()}.use { stalled ->
                        stalled.soTimeout=2000
                        // Server intentionally sends no initial nonce: client waits in blocking read.
                        delay(100)
                        withTimeout(2000L){sending.cancelAndJoin()}
                        assertFailsWith<CancellationException> { sending.await() }
                        // No application data was sent; orderly EOF or an explicit peer reset
                        // both prove the connection ended, but a read timeout does not.
                        val ended=withContext(Dispatchers.IO){
                            try { stalled.getInputStream().read()==-1 }
                            catch(e:java.net.SocketException) {
                                e.message?.contains("reset",ignoreCase=true)==true
                            }
                        }
                        assertTrue(ended,"Cancelled connection must close, not remain readable")
                    }
                }
            }
        }
        assertEquals(2,sa.pending().size)
        assertEquals(2,sb.pending().size)
    }

    @Test fun nsdContractAcceptsOnlyVersionedEkrvisionPrivateLanServices() {
        fun attrs(name: String = "eRKVISION", version: String = "1") = mapOf(
            HouseholdNsdContract.TXT_FRIENDLY_NAME to name.encodeToByteArray(),
            HouseholdNsdContract.TXT_PROTOCOL_VERSION to version.encodeToByteArray(),
        )
        assertTrue(HouseholdNsdContract.isCompatible("eRKVISION", "_erkvhouse._tcp.", attrs()))
        assertTrue(HouseholdNsdContract.isCompatible("eRKVISION (2)", "_erkvhouse._tcp", attrs()))
        assertFalse(HouseholdNsdContract.isCompatible("Other", "_erkvhouse._tcp.", attrs()))
        assertFalse(HouseholdNsdContract.isCompatible("eRKVISION", "_http._tcp.", attrs()))
        assertFalse(HouseholdNsdContract.isCompatible("eRKVISION", "_erkvhouse._tcp.", attrs(version = "2")))
        assertFalse(HouseholdNsdContract.isCompatible("eRKVISION", "_erkvhouse._tcp.", emptyMap()))
        assertTrue(HouseholdNsdContract.isPrivateIpv4("10.0.0.9"))
        assertTrue(HouseholdNsdContract.isPrivateIpv4("172.31.0.8"))
        assertTrue(HouseholdNsdContract.isPrivateIpv4("192.168.254.1"))
        assertFalse(HouseholdNsdContract.isPrivateIpv4("8.8.8.8"))
        assertFalse(HouseholdNsdContract.isPrivateIpv4("172.32.0.1"))
        assertFalse(HouseholdNsdContract.isPrivateIpv4("192.168.1.999"))
        assertFalse(HouseholdNsdContract.isPrivateIpv4("127.0.0.1"))
        assertFalse(HouseholdNsdContract.isPrivateIpv4("192.168.1.01"))
        assertTrue(HouseholdNsdContract.isOnLinkIpv4("192.168.1.20","192.168.1.10",24))
        assertFalse(HouseholdNsdContract.isOnLinkIpv4("192.168.2.20","192.168.1.10",24))
        assertFalse(HouseholdNsdContract.isOnLinkIpv4("192.168.1.255","192.168.1.10",24))
        assertFalse(HouseholdNsdContract.isOnLinkIpv4("192.168.1.0","192.168.1.10",24))
        assertFalse(HouseholdNsdContract.isOnLinkIpv4("192.168.1.10","192.168.1.10",24))
        assertTrue(HouseholdNsdContract.isOnLinkIpv4("10.0.0.1","10.0.0.0",31))
        assertFalse(HouseholdNsdContract.isOnLinkIpv4("10.0.0.1","10.0.0.0",32))
        assertTrue(HouseholdNsdContract.isValidPort(48721))
        assertFalse(HouseholdNsdContract.isValidPort(80))
        assertFalse(HouseholdNsdContract.isValidPort(65536))
    }
}
