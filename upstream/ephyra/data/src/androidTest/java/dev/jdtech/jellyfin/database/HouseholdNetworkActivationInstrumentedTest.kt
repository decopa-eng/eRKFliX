package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.device.HouseholdAndroidKeyVault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.profiles.service.*
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exact app store adapter with real TCP enrollment and data delivery.
 * One emulator; synthetic issuer and actual Keystore-protected joiner. */
@RunWith(AndroidJUnit4::class)
class HouseholdNetworkActivationInstrumentedTest {
    @Test fun realTcpEnrollmentActivatesExistingProfileStoreAndRevocationStopsNetwork()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        fun id()=UUID.randomUUID().toString()
        val pair=id();val a=id();val b=id();val logical=HouseholdSyncKey(id(),id())
        val scope=setOf(logical)
        val ma=HouseholdMediaKey("local-document","a".repeat(64))
        val mb=HouseholdMediaKey("local-document","b".repeat(64))
        fun snapshot(local:String,media:HouseholdMediaKey)=HouseholdProfiles(
            profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        fun ledger(local:String,peer:String)=HouseholdPeerState(pair,local,peer,scope,setOf(logical.profileId))
        val invite=HouseholdEnrollment.newOutOfBandSecret()
        val root=File(context.noBackupFilesDir,"ci-network-activation-"+pair)
        require(root.mkdir())
        val adapter=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
        val issuerFile=File(root,"ci-issuer.enc")
        val issuerDisk=ByteArray(32){(it+40).toByte()}
        val expiry=System.currentTimeMillis()+120000
        val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        val vault=HouseholdAndroidKeyVault(context)
        suspend fun rejected(block:suspend()->Unit){
            var failed=false
            try{block()}catch(_:Exception){failed=true}
            assertTrue(failed)
        }
        try {
            adapter.update{snapshot(b,mb)}
            assertEquals(HouseholdMigratingStore.PairingState.LOCAL_ONLY,adapter.syncStatus().state)
            val legacy=File(root,"profiles.json").readBytes()
            val keys=coroutineScope {
                ServerSocket(0,1,loop).use{server->
                    server.soTimeout=7000
                    val issuer=async(Dispatchers.IO){
                        HouseholdEnrollmentTcp.issue(server.accept(),
                            HouseholdEnrollmentFlow.issuer(invite,pair,a,b,scope,expiry),true)
                    }
                    val joined=withContext(Dispatchers.IO){
                        HouseholdEnrollmentTcp.join(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort),
                            HouseholdEnrollmentFlow.joiner(invite,pair,b,a,scope,expiry),true)
                    }
                    issuer.await() to joined
                }
            }
            try {
                assertArrayEquals(keys.first,keys.second)
                adapter.activateConfirmed(ledger(b,a),listOf(HouseholdLocalBinding(logical,b,mb)),keys.second,true)
                assertArrayEquals(legacy,File(root,"profiles.json").readBytes())
                assertEquals(HouseholdMigratingStore.PairingState.ACTIVE,adapter.syncStatus().state)
                HouseholdPairedStore(issuerFile,issuerDisk,pair).use{sa->
                    sa.initialize(snapshot(a,ma),ledger(a,b),listOf(HouseholdLocalBinding(logical,a,ma)))
                    HouseholdPeerEnvelope(keys.first,pair,a,b).use{ea->
                        val da=HouseholdTcpDelivery(sa,ea)
                        suspend fun pushIssuer()=coroutineScope {
                            ServerSocket(0,1,loop).use{server->
                                server.soTimeout=7000
                                val receiving=async(Dispatchers.IO){adapter.receiveOne(server.accept(),true)}
                                assertTrue(da.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)))
                                receiving.await()
                            }
                        }
                        suspend fun pushAdapter()=coroutineScope {
                            ServerSocket(0,1,loop).use{server->
                                server.soTimeout=7000
                                val receiving=async(Dispatchers.IO){da.receiveOne(server.accept())}
                                assertTrue(adapter.sendOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort),true))
                                receiving.await()
                            }
                        }
                        repeat(2){pushIssuer();pushAdapter()}
                        HouseholdProfileService(sa).recordPlayback(a,ma,32100,false)
                        HouseholdProfileService(adapter).setFavorite(b,mb,true)
                        pushIssuer();pushAdapter()
                        assertEquals(32100L,adapter.read().viewing.single().positionMs)
                        assertTrue(sa.read().viewing.single().favorite)
                        assertEquals(mb,adapter.read().viewing.single().media)
                        assertEquals(0,adapter.syncStatus().pendingCount)
                        val endpoint=HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",50000)
                        rejected{adapter.sendOne(endpoint,false)}
                        adapter.revokeNetwork(true)
                        assertEquals(HouseholdMigratingStore.PairingState.REVOKED,adapter.syncStatus().state)
                        rejected{adapter.sendOne(endpoint,true)}
                    }
                }
                val restarted=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
                assertEquals(HouseholdMigratingStore.PairingState.REVOKED,restarted.syncStatus().state)
                assertEquals(32100L,restarted.read().viewing.single().positionMs)
                assertTrue(restarted.read().viewing.single().favorite)
                HouseholdProfileService(restarted).recordPlayback(b,mb,43000,false)
                assertEquals(43000L,restarted.read().viewing.single().positionMs)
                assertEquals(0,restarted.syncStatus().pendingCount)
            }finally{keys.first.fill(0);keys.second.fill(0)}
        }finally{
            vault.destroyRevoked(pair)
            val alias="erkvision.household.wrap.v2.disk."+pair
            val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
            if(ks.containsAlias(alias))ks.deleteEntry(alias)
            File(context.noBackupFilesDir,"household-pair-keys/"+alias+".enc").delete()
            root.deleteRecursively();invite.fill(0);issuerDisk.fill(0)
        }
    }
}
