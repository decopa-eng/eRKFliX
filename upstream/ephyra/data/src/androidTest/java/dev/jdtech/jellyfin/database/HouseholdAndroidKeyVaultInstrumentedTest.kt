package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.device.HouseholdAndroidKeyVault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.profiles.service.HouseholdPairedStore
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HouseholdAndroidKeyVaultInstrumentedTest {
    @Test fun actualKeystoreWrappingReopenWrongScopeAndRevocation()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val pair=UUID.randomUUID().toString()
        val local=UUID.randomUUID().toString()
        val peer=UUID.randomUUID().toString()
        val logical=HouseholdSyncKey(UUID.randomUUID().toString(),UUID.randomUUID().toString())
        val media=HouseholdMediaKey("local-document","a".repeat(64))
        val binding=HouseholdLocalBinding(logical,local,media)
        val initial=HouseholdProfiles(profiles=listOf(HouseholdProfile(local,"Local")),activeId=local,
            viewing=listOf(HouseholdViewingState(local,media)))
        val ledger=HouseholdPeerState(pair,local,peer,setOf(logical),setOf(logical.profileId))
        val wire=ByteArray(32){(it+17).toByte()}
        val vault=HouseholdAndroidKeyVault(context)
        val prefix="erkvision.household.wrap.v2."
        val wireAlias=prefix+"wire."+pair
        val diskAlias=prefix+"disk."+pair
        val dir=File(context.noBackupFilesDir,"household-pair-keys")
        val file=File(dir,wireAlias+".enc")
        val diskFile=File(dir,diskAlias+".enc")
        val profileFile=File(context.noBackupFilesDir,"ci-paired-"+pair+".enc")
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        fun rejects(block:()->Unit) {
            var rejected=false
            try{block()}catch(_:Exception){rejected=true}
            assertTrue("operation must reject",rejected)
        }
        try {
            rejects{vault.open(pair,local,peer).close()}
            vault.create(pair,local,peer,wire)
            assertNull(ks.getKey(wireAlias,null).encoded)
            assertNull(ks.getKey(diskAlias,null).encoded)
            assertEquals(61L,file.length())
            assertEquals(61L,diskFile.length())
            val before=file.readBytes()
            val diskBefore=diskFile.readBytes()
            vault.open(pair,local,peer).use{
                assertArrayEquals(wire,it.wire)
                assertFalse(wire.contentEquals(it.disk))
                HouseholdPairedStore(profileFile,it.disk,pair).use{paired->
                    paired.initialize(initial,ledger,listOf(binding))
                    HouseholdProfileService(paired).recordPlayback(local,media,12345,false)
                    HouseholdProfileService(paired).setFavorite(local,media,true)
                    paired.revoke()
                    assertTrue(paired.pending().isEmpty())
                }
            }
            val reopened=HouseholdAndroidKeyVault(context)
            rejects{reopened.create(pair,local,peer,wire)}
            rejects{reopened.open(pair,peer,local).close()}
            assertArrayEquals(before,file.readBytes())
            file.writeBytes(before.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()})
            rejects{reopened.open(pair,local,peer).close()}
            file.writeBytes(before)
            reopened.destroyRevoked(pair)
            assertFalse(file.exists())
            assertFalse(ks.containsAlias(wireAlias))
            assertTrue(ks.containsAlias(diskAlias))
            assertArrayEquals(diskBefore,diskFile.readBytes())
            file.writeBytes(before)
            rejects{HouseholdAndroidKeyVault(context).open(pair,local,peer).close()}
            rejects{reopened.create(pair,local,peer,wire)}
            val disk=HouseholdAndroidKeyVault(context).openDisk(pair,local,peer)
            try {
                HouseholdPairedStore(profileFile,disk,pair).use{paired->
                    assertEquals(12345L,paired.read().viewing.single().positionMs)
                    assertTrue(paired.read().viewing.single().favorite)
                    assertTrue(paired.pending().isEmpty())
                    HouseholdProfileService(paired).recordPlayback(local,media,20000,false)
                    assertEquals(20000L,paired.read().viewing.single().positionMs)
                    assertTrue(paired.pending().isEmpty())
                }
            }finally{disk.fill(0)}
        }finally{
            // Destructive cleanup limited to fresh synthetic test files and aliases.
            vault.destroyRevoked(pair)
            if(ks.containsAlias(diskAlias))ks.deleteEntry(diskAlias)
            diskFile.delete();file.delete();profileFile.delete();wire.fill(0)
        }
    }

    @Test fun foreignKeyFilesRejectCreationReadAndRevocationWithoutLosingDiskKey() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val pair=UUID.randomUUID().toString()
        val local=UUID.randomUUID().toString()
        val peer=UUID.randomUUID().toString()
        val wire=ByteArray(32){(it+31).toByte()}
        val vault=HouseholdAndroidKeyVault(context)
        val root=File(context.noBackupFilesDir,"household-pair-keys")
        val wireAlias="erkvision.household.wrap.v2.wire."+pair
        val diskAlias="erkvision.household.wrap.v2.disk."+pair
        val wireFile=File(root,wireAlias+".enc")
        val diskFile=File(root,diskAlias+".enc")
        val foreign=File(root,"ci-foreign-"+pair)
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        try {
            assertTrue(root.isDirectory || root.mkdir())
            Files.createSymbolicLink(wireFile.toPath(),foreign.toPath())
            assertTrue(runCatching{vault.create(pair,local,peer,wire)}.isFailure)
            assertFalse(ks.containsAlias(wireAlias))
            assertFalse(ks.containsAlias(diskAlias))
            assertTrue(Files.isSymbolicLink(wireFile.toPath()))
            Files.delete(wireFile.toPath())
            vault.create(pair,local,peer,wire)
            val diskBefore=diskFile.readBytes()
            val disk=vault.openDisk(pair,local,peer)
            try {
                Files.move(wireFile.toPath(),foreign.toPath())
                val foreignBytes=foreign.readBytes()
                Files.createSymbolicLink(wireFile.toPath(),foreign.toPath())
                assertTrue(runCatching{HouseholdAndroidKeyVault(context).openWire(pair,local,peer)}.isFailure)
                assertTrue(runCatching{vault.destroyRevoked(pair)}.isFailure)
                assertFalse(ks.containsAlias(wireAlias))
                assertTrue(ks.containsAlias(diskAlias))
                assertTrue(Files.isSymbolicLink(wireFile.toPath()))
                assertArrayEquals(foreignBytes,foreign.readBytes())
                assertArrayEquals(diskBefore,diskFile.readBytes())
                val reopened=HouseholdAndroidKeyVault(context).openDisk(pair,local,peer)
                try{assertArrayEquals(disk,reopened)}finally{reopened.fill(0)}
                Files.delete(wireFile.toPath())
                assertTrue(wireFile.mkdir())
                assertTrue(runCatching{vault.destroyRevoked(pair)}.isFailure)
                assertTrue(wireFile.isDirectory)
                assertTrue(wireFile.delete())
                vault.destroyRevoked(pair)
            }finally{disk.fill(0)}
        }finally{
            Files.deleteIfExists(wireFile.toPath())
            vault.destroyRevoked(pair)
            if(ks.containsAlias(diskAlias))ks.deleteEntry(diskAlias)
            diskFile.delete();foreign.delete();wire.fill(0)
        }
    }
}
