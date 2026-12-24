package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import java.nio.file.Files
import javax.crypto.AEADBadTagException
import kotlin.test.*
import org.junit.jupiter.api.Test

class HouseholdPeerJournalTest {
    private val a="00000000-0000-0000-0000-000000000001"
    private val b="00000000-0000-0000-0000-000000000002"
    private val p="00000000-0000-0000-0000-000000000003"
    private val m="00000000-0000-0000-0000-000000000004"
    private val pairing="00000000-0000-0000-0000-000000000005"
    private val key=HouseholdSyncKey(p,m)
    private val initial=HouseholdPeerState(pairing,b,a,setOf(key),setOf(p))
    private val secret=ByteArray(32){it.toByte()}
    private val diskKey=ByteArray(32){(it+50).toByte()}
    private fun packet(n:Long,value:Boolean=true):ByteArray {
        val rev=HouseholdRevision(n,a)
        return HouseholdPeerEnvelope(secret,pairing,a,b).use {
            it.seal(HouseholdPeerUpdate(pairing,n,rev,viewing=HouseholdViewingPatch(key,favorite=HouseholdVersioned(rev,value))))
        }
    }
    private fun withFile(block:(File)->Unit) {
        val dir=Files.createTempDirectory("peer-journal-test").toFile()
        try {block(File(dir,"state.enc"))} finally {dir.deleteRecursively()}
    }

    @Test
    fun restartPreservesCommittedSequenceAndRejectsReplay()=withFile { file ->
        HouseholdPeerEnvelope(secret,pairing,b,a).use { receiver ->
            HouseholdPeerJournal(file,diskKey,pairing).use {
                it.initialize(initial)
                assertEquals(1L,it.receive(receiver,packet(1)).sequence)
            }
            HouseholdPeerJournal(file,diskKey,pairing).use {
                assertEquals(true,it.read().viewing.single().favorite?.value)
                assertFailsWith<IllegalArgumentException>{it.receive(receiver,packet(1))}
                assertEquals(false,it.receive(receiver,packet(2,false)).viewing.single().favorite?.value)
            }
        }
    }
    @Test
    fun badPacketLeavesExactCommittedFileUnchanged()=withFile {file ->
        HouseholdPeerJournal(file,diskKey,pairing).use { journal ->
            journal.initialize(initial)
            val before=file.readBytes()
            HouseholdPeerEnvelope(secret,pairing,b,a).use {receiver ->
                val corrupt=packet(1).apply {this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()}
                assertFailsWith<AEADBadTagException>{journal.receive(receiver,corrupt)}
                assertContentEquals(before,file.readBytes())
                assertEquals(initial,journal.read())
            }
        }
    }
    @Test
    fun revocationSurvivesReopenAndCannotBeInitializedAgain()=withFile {file ->
        HouseholdPeerJournal(file,diskKey,pairing).use {it.initialize(initial);assertTrue(it.revoke().revoked)}
        HouseholdPeerJournal(file,diskKey,pairing).use {journal ->
            assertTrue(journal.read().revoked)
            assertFailsWith<IllegalStateException>{journal.initialize(initial)}
            HouseholdPeerEnvelope(secret,pairing,b,a).use {
                assertFailsWith<IllegalArgumentException>{journal.receive(it,packet(1))}
            }
        }
    }
    @Test
    fun tamperWrongKeyAndMissingStateFailClosed()=withFile {file ->
        HouseholdPeerJournal(file,diskKey,pairing).use {journal ->
            assertFailsWith<java.nio.file.NoSuchFileException>{journal.read()}
            journal.initialize(initial)
            HouseholdPeerJournal(file,ByteArray(32){9},pairing).use {
                assertFailsWith<AEADBadTagException>{it.read()}
            }
            val corrupted=file.readBytes().apply {this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()}
            file.writeBytes(corrupted)
            assertFailsWith<AEADBadTagException>{journal.read()}
            assertContentEquals(corrupted,file.readBytes())
        }
    }
    @Test
    fun encryptedSnapshotDoesNotExposeLogicalProfileIdentity()=withFile {file ->
        HouseholdPeerJournal(file,diskKey,pairing).use {
            it.initialize(initial)
            assertFalse(file.readBytes().decodeToString().contains(p))
            assertEquals(initial,it.read())
        }
    }
}
