package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalAudioChoiceTest {
    @Test fun defaultNeverRequestsProcessing() {
        for (available in listOf(false,true)) for (subtitle in listOf(false,true)) {
            assertNull(localAudioChoiceForResult(null, available, subtitle))
        }
    }

    @Test fun explicitChoicesRequireAvailableStandaloneVideoRoute() {
        for (choice in LocalAudioChoice.entries) {
            assertEquals(choice, localAudioChoiceForResult(choice.name,true,false))
            assertThrows(IllegalArgumentException::class.java) { localAudioChoiceForResult(choice.name,false,false) }
            assertThrows(IllegalArgumentException::class.java) { localAudioChoiceForResult(choice.name,true,true) }
        }
    }

    @Test fun unknownRestoredChoiceIsRejectedNotSilentlyApplied() {
        for (name in listOf("", "OFF", "PRESERVE_OUTPUT", "night", "unknown")) {
            assertThrows(IllegalArgumentException::class.java) { localAudioChoiceForResult(name,true,false) }
        }
    }
}
