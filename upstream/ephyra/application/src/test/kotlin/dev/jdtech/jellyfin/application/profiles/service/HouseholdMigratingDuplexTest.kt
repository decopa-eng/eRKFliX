package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.port.HouseholdKeyVault
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdMigratingDuplexTest {
    private val pair="00000000-0000-0000-0000-000000000003"
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val logical=HouseholdSyncKey("00000000-0000-0000-0000-000000000004","00000000-0000-0000-0000-000000000005")
    private val secret=ByteArray(32){it.toByte()}
    private val mediaA=HouseholdMediaKey("local-document","a".repeat(64))
    private val mediaB=HouseholdMediaKey("local-document","b".repeat(64))
    private val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private suspend fun setup(root:File,local:String,peer:String,media:HouseholdMediaKey):HouseholdMigratingStore {
        val snapshot=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,viewing=listOf(HouseholdViewingState(local,media)))
        val legacy=InMemoryHouseholdProfileStore(snapshot)
        val vault=InMemoryHouseholdKeyVault()
        vault.create(pair,local,peer,secret)
        val store=HouseholdMigratingStore(legacy,{vault},root)
        store.activateConfirmed(HouseholdPeerState(pair,local,peer,setOf(logical),setOf(logical.profileId)),
            listOf(HouseholdLocalBinding(logical,local,media)),secret,true)
        return store
    }
    @Test fun migratedStoresExchangeBothDirectionsOnOneConnection()=runBlocking {
        val dir=Files.createTempDirectory("migrating-duplex").toFile()
        try{
            val sa=setup(File(dir,"a"),a,b,mediaA);val sb=setup(File(dir,"b"),b,a,mediaB)
            HouseholdProfileService(sa).recordPlayback(a,mediaA,32100,false)
            HouseholdProfileService(sb).setFavorite(b,mediaB,true)
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val receiver=async(Dispatchers.IO){sb.respondDuplex(server.accept())}
                val sent=sa.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort))
                val received=receiver.await()
                assertTrue(sent.sent&&sent.received&&received.sent&&received.received)
            }
            assertEquals(32100L,sb.read().viewing.single().positionMs)
            assertTrue(sa.read().viewing.single().favorite)
            assertTrue(sa.syncStatus().pendingCount==0&&sb.syncStatus().pendingCount==0)
            sa.revokeNetwork(true)
            assertFails{sa.exchangeDuplex(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",4444))}
        }finally{dir.deleteRecursively()}
    }
}
