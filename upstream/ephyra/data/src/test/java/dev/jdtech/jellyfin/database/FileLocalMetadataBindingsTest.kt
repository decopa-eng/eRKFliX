package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileLocalMetadataBindingsTest {
    @get:Rule val folder = TemporaryFolder()
    private fun file() = File(folder.root, "metadata.json")
    private fun scope(profile: String = "one", edition: String = "") =
        LocalMetadataScope(profile, HouseholdMediaKey("local-document", "a".repeat(64), edition))
    private val movie = MetadataId(MetadataKind.MOVIE, 42)
    private val tv = MetadataId(MetadataKind.TV, 42)

    @Test fun restartAndProfileEditionIsolation() = runBlocking {
        val store = FileLocalMetadataBindings(file())
        store.replace(scope(), null, movie)
        store.replace(scope("two"), null, tv)
        store.replace(scope(edition = "alternate"), null, tv)
        val reopened = FileLocalMetadataBindings(file())
        assertEquals(movie, reopened.find(scope()))
        assertEquals(tv, reopened.find(scope("two")))
        assertEquals(tv, reopened.find(scope(edition = "alternate")))
        assertNull(reopened.find(scope("three")))
        assertFalse(file().readText().contains("https://"))
    }

    @Test fun staleSelectionCannotOverwriteAndExplicitUnbind() = runBlocking {
        val store = FileLocalMetadataBindings(file())
        store.replace(scope(), null, movie)
        val before = file().readBytes()
        assertTrue(runCatching { store.replace(scope(), null, tv) }.isFailure)
        assertArrayEquals(before, file().readBytes())
        store.replace(scope(), movie, tv)
        store.replace(scope(), tv, null)
        assertNull(FileLocalMetadataBindings(file()).find(scope()))
    }

    @Test fun profileRemovalOnlyRemovesOwnAssociations() = runBlocking {
        val store = FileLocalMetadataBindings(file())
        store.replace(scope(), null, movie)
        store.replace(scope("two"), null, tv)
        store.removeProfile("one")
        assertNull(store.find(scope()))
        assertEquals(tv, store.find(scope("two")))
    }

    @Test fun batchRemovalPreservesUnrelatedProfilesAfterReopen(): Unit = runBlocking {
        val store = FileLocalMetadataBindings(file())
        store.replace(scope(), null, movie)
        store.replace(scope("two"), null, tv)
        store.replace(scope("three"), null, movie)
        store.replace(scope("two", "alternate"), null, movie)
        val before = file().readBytes()
        assertTrue(runCatching { store.removeProfiles(setOf("one", "")) }.isFailure)
        assertArrayEquals(before, file().readBytes())
        store.removeProfiles(setOf("one", "two"))
        val reopened = FileLocalMetadataBindings(file())
        assertNull(reopened.find(scope()))
        assertNull(reopened.find(scope("two")))
        assertNull(reopened.find(scope("two", "alternate")))
        assertEquals(movie, reopened.find(scope("three")))
        val after = file().readBytes()
        reopened.removeProfiles(emptySet())
        reopened.removeProfiles(setOf("one", "two"))
        assertArrayEquals(after, file().readBytes())
    }

    @Test fun corruptVersionDuplicateAndOversizeFailClosed() = runBlocking {
        val store = FileLocalMetadataBindings(file())
        store.replace(scope(), null, movie)
        val valid = file().readText()
        val row = valid.substringAfter("[", "").substringBeforeLast("]")
        for (invalid in listOf("{", valid.replace("\"version\":1", "\"version\":2"),
                """{"version":1,"entries":[$row,$row]}""", "x".repeat(1048577))) {
            file().writeText(invalid)
            assertTrue(runCatching { store.replace(scope(), movie, tv) }.isFailure)
            assertEquals(invalid, file().readText())
        }
    }

    @Test fun rejectRemoteAndPathLikeIdentity() {
        assertTrue(runCatching { LocalMetadataScope("one", HouseholdMediaKey("jellyfin", "a".repeat(64))) }.isFailure)
        assertTrue(runCatching { LocalMetadataScope("one", HouseholdMediaKey("local-document", "/sdcard/film.mp4")) }.isFailure)
    }
}
