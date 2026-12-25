package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.profiles.service.HouseholdMigratingStore

import dev.jdtech.jellyfin.device.HouseholdAndroidKeyVault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HouseholdMigrationInstrumentedTest {
    @Test fun explicitMigrationPreservesLegacyAndRevocationKeepsCurrentLocalState()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        fun id()=UUID.randomUUID().toString()
        val pair=id();val local=id();val peer=id()
        val replacement=id()
        val logical=HouseholdSyncKey(id(),id())
        val media=HouseholdMediaKey("local-document","a".repeat(64))
        val binding=HouseholdLocalBinding(logical,local,media)
        val ledger=HouseholdPeerState(pair,local,peer,setOf(logical),setOf(logical.profileId))
        val root=File(context.noBackupFilesDir,"ci-migration-"+pair)
        val legacy=File(root,"profiles.json")
        val marker=File(root,"paired-active-v1")
        val wire=ByteArray(32){it.toByte()}
        val state=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media,positionMs=12345,favorite=true)))
        val vault=HouseholdAndroidKeyVault(context)
        suspend fun rejects(block:suspend()->Unit) {
            var rejected=false
            try{block()}catch(_:Exception){rejected=true}
            assertTrue(rejected)
        }
        try {
            val store=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
            store.update{state}
            val old=legacy.readBytes()
            rejects{store.activateConfirmed(ledger,listOf(binding),wire,false)}
            assertFalse(marker.exists())
            assertArrayEquals(old,legacy.readBytes())
            store.activateConfirmed(ledger,listOf(binding),wire,true)
            assertEquals(state,store.read())
            assertTrue(marker.isFile)
            HouseholdProfileService(store).recordPlayback(local,media,34567,false)
            assertArrayEquals(old,legacy.readBytes())
            val restarted=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
            assertEquals(34567L,restarted.read().viewing.single().positionMs)
            rejects{restarted.activateConfirmed(ledger,listOf(binding),wire,true)}
            restarted.revokeNetwork(true)
            rejects{vault.open(pair,local,peer).close()}
            val revoked=HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root)
            assertTrue(revoked.read().viewing.single().favorite)
            HouseholdProfileService(revoked).recordPlayback(local,media,45678,false)
            assertEquals(45678L,revoked.read().viewing.single().positionMs)
            assertArrayEquals(old,legacy.readBytes())
            val previousArchive=File(root,"paired-"+pair+".enc")
            val previousBytes=previousArchive.readBytes()
            val current=revoked.read()
            val newLedger=ledger.copy(pairingId=replacement)
            rejects{revoked.activateConfirmed(newLedger,listOf(binding),wire,false)}
            revoked.activateConfirmed(newLedger,listOf(binding),ByteArray(32){(it+32).toByte()},true)
            assertEquals(current,revoked.read())
            assertArrayEquals(previousBytes,previousArchive.readBytes())
            rejects{vault.openWire(pair,local,peer)}
            val repaired=HouseholdMigratingStore(FileHouseholdProfileStore(legacy),{HouseholdAndroidKeyVault(context)},root)
            assertEquals(current,repaired.read())
            assertEquals(HouseholdMigratingStore.PairingState.ACTIVE,repaired.syncStatus().state)
            // A corrupt committed marker must not silently restore the old 12345 ms.
            marker.writeText("invalid")
            rejects{HouseholdMigratingStore(FileHouseholdProfileStore(File(root,"profiles.json")),{HouseholdAndroidKeyVault(context)},root).read()}
            assertArrayEquals(old,legacy.readBytes())
        }finally{
            for(identity in listOf(pair,replacement)){
                vault.destroyRevoked(identity)
                val alias="erkvision.household.wrap.v2.disk."+identity
                val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
                if(ks.containsAlias(alias))ks.deleteEntry(alias)
                File(context.noBackupFilesDir,"household-pair-keys/"+alias+".enc").delete()
            }
            root.deleteRecursively();wire.fill(0)
        }
    }
}
