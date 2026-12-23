package dev.jdtech.jellyfin.database

import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileHouseholdProfileStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun restartPreservesLocalProfilesAndState() = runBlocking {
        val file = File(directory.root, "profiles.json")
        val service = HouseholdProfileService(FileHouseholdProfileStore(file)) { "local-1" }
        service.create("Ev")
        service.recordPlayback("local-1", HouseholdMediaKey("local", "movie"), 42, false)
        assertEquals(service.snapshot(), FileHouseholdProfileStore(file).read())
    }

    @Test
    fun malformedSnapshotIsNotSilentlyReset() = runBlocking {
        val file = File(directory.root, "profiles.json")
        file.writeText("{invalid")
        val store = FileHouseholdProfileStore(file)
        assertTrue(runCatching { store.update { it } }.isFailure)
        assertEquals("{invalid", file.readText())
    }

    @Test
    fun failedTransformDoesNotOverwriteSnapshot() = runBlocking {
        val file = File(directory.root, "profiles.json")
        val store = FileHouseholdProfileStore(file)
        HouseholdProfileService(store) { "one" }.create("One")
        val bytes = file.readBytes().toList()
        assertTrue(runCatching { store.update { error("refuse") } }.isFailure)
        assertEquals(bytes, file.readBytes().toList())
    }
}
