package dev.jdtech.jellyfin.core.presentation.household

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdBackup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdBackupControlsTest {
    @Test
    fun boundedReadPreservesBytesAndRejectsExcess() {
        val bytes = ByteArray(16385) { it.toByte() }
        assertArrayEquals(bytes, readBackup(bytes.inputStream()))
        assertTrue(runCatching { readBackup(ByteArray(HouseholdBackup.MAX_BYTES + 1).inputStream()) }.isFailure)
    }
}
