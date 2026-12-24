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
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** One disposable Android app with two independent profile stores and real
 * loopback sockets. Only the joiner uses its actual Android Keystore;
 * the issuer disk key is synthetic test data, not a second device vault. */
@RunWith(AndroidJUnit4::class)
class HouseholdEnrollmentAndroidIntegrationTest {
    @Test fun confirmedEnrollmentEnablesAuthenticatedProfileDeliveryAndLocalRevocation()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        fun id()=UUID.randomUUID().toString()
        val pair=id(); val a=id(); val b=id();val logical=HouseholdSyncKey(id(),id())
        val scope=setOf(logical)
        val ma=HouseholdMediaKey("local-document","a".repeat(64))
        val mb=HouseholdMediaKey("local-document","b".repeat(64))
        fun snapshot(local:String,media:HouseholdMediaKey)=HouseholdProfiles(
            profiles=listOf(HouseholdProfile(local,"Synthetic local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        fun ledger(local:String,peer:String)=HouseholdPeerState(pair,local,peer,scope,setOf(logical.profileId))
        val invite=HouseholdEnrollment.newOutOfBandSecret()
        val issuerDisk=ByteArray(32).also(SecureRandom()::nextBytes)
        val dir=File(context.noBackupFilesDir,"ci-pair-integration-"+pair)
        require(dir.mkdir())
        val fa=File(dir,"issuer.enc");val fb=File(dir,"joiner.enc")
        val vault=HouseholdAndroidKeyVault(context)
        val wireAlias="erkvision.household.wrap.v2.wire."+pair
        val diskAlias="erkvision.household.wrap.v2.disk."+pair
        val keyDir=File(context.noBackupFilesDir,"household-pair-keys")
        val expiry=System.currentTimeMillis()+120000
        val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        suspend fun deliver(from:HouseholdTcpDelivery,to:HouseholdTcpDelivery)=coroutineScope {
            ServerSocket(0,1,loop).use{server->
                server.soTimeout=7000
                val received=async(Dispatchers.IO){to.receiveOne(server.accept())}
                assertTrue(from.deliverOne(HouseholdTcpDelivery.Endpoint.privateIpv4("127.0.0.1",server.localPort)))
                received.await()
            }
        }
        try {
            HouseholdEnrollmentFlow.issuer(invite,pair,a,b,scope,expiry).use{issuer->
                HouseholdEnrollmentFlow.joiner(invite,pair,b,a,scope,expiry).use{joiner->
                    val response=joiner.respond(issuer.challenge(),true)
                    val finish=issuer.accept(response,true)
                    joiner.finish(finish,true).use{result->
                        val wire=issuer.confirm(result.confirmation,true)
                        try {
                            assertArrayEquals(wire,result.wire)
                            vault.create(pair,b,a,result.wire)
                            vault.open(pair,b,a).use{keys->
                                HouseholdPairedStore(fa,issuerDisk,pair).use{sa->
                                    HouseholdPairedStore(fb,keys.disk,pair).use{sb->
                                        sa.initialize(snapshot(a,ma),ledger(a,b),listOf(HouseholdLocalBinding(logical,a,ma)))
                                        sb.initialize(snapshot(b,mb),ledger(b,a),listOf(HouseholdLocalBinding(logical,b,mb)))
                                        HouseholdPeerEnvelope(wire,pair,a,b).use{ea->
                                            HouseholdPeerEnvelope(keys.wire,pair,b,a).use{eb->
                                                val da=HouseholdTcpDelivery(sa,ea);val db=HouseholdTcpDelivery(sb,eb)
                                                repeat(2){deliver(da,db);deliver(db,da)}
                                                HouseholdProfileService(sa).recordPlayback(a,ma,34567,false)
                                                HouseholdProfileService(sb).setFavorite(b,mb,true)
                                                deliver(da,db);deliver(db,da)
                                                assertEquals(34567L,sa.read().viewing.single().positionMs)
                                                assertEquals(34567L,sb.read().viewing.single().positionMs)
                                                assertTrue(sa.read().viewing.single().favorite)
                                                assertTrue(sb.read().viewing.single().favorite)
                                                assertEquals(ma,sa.read().viewing.single().media)
                                                assertEquals(mb,sb.read().viewing.single().media)
                                                assertTrue(sa.pending().isEmpty()&&sb.pending().isEmpty())
                                                sb.revoke()
                                                assertTrue(sb.pending().isEmpty())
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {wire.fill(0)}
                    }
                }
            }
            // All live envelopes closed. Destroy only wire wrapping key.
            vault.destroyRevoked(pair)
            var rejected=false
            try{vault.open(pair,b,a).close()}catch(_:Exception){rejected=true}
            assertTrue(rejected)
            val disk=vault.openDisk(pair,b,a)
            try {
                HouseholdPairedStore(fb,disk,pair).use{local->
                    assertEquals(34567L,local.read().viewing.single().positionMs)
                    assertTrue(local.read().viewing.single().favorite)
                    HouseholdProfileService(local).recordPlayback(b,mb,45678,false)
                    assertEquals(45678L,local.read().viewing.single().positionMs)
                    assertTrue(local.pending().isEmpty())
                }
            } finally {disk.fill(0)}
        } finally {
            // Fresh test identities only.
            vault.destroyRevoked(pair)
            val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
            if(ks.containsAlias(diskAlias))ks.deleteEntry(diskAlias)
            File(keyDir,wireAlias+".enc").delete()
            File(keyDir,diskAlias+".enc").delete()
            dir.deleteRecursively();invite.fill(0);issuerDisk.fill(0)
        }
    }
}
