package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalVoiceSearchTest {
    @Test
    fun onlyUsableBoundedQueriesAreReturned() {
        assertNull(localVoiceQuery(null))
        assertNull(localVoiceQuery(listOf(" ", "a".repeat(181))))
        assertEquals("İstanbul ışık", localVoiceQuery(listOf(" ", " İstanbul ışık ", "other")))
        assertEquals("Film", localVoiceQuery(listOf("Fi\u0000lm")))
        assertEquals("a".repeat(180), localVoiceQuery(listOf("a".repeat(180))))
    }

    @Test
    fun limitsAndNormalizesUntrustedRecognitionAlternatives() {
        assertNull(localVoiceQuery(listOf(" ", "", "\u0000", "fourth")))
        assertEquals("İstanbul", localVoiceQuery(listOf("a".repeat(721), "I\u0307stanbul")))
        assertEquals("ışık", localVoiceQuery(listOf("\u202eışık\u202c")))
        assertNull(localVoiceQuery(listOf("\u0000".repeat(720))))
        assertNull(localVoiceQuery(listOf("a".repeat(181), "b".repeat(721))))
    }

    @Test
    fun canceledAndSupersededSessionsCannotDeliver() {
        val gate = LocalVoiceSession()
        val first = gate.begin()
        assertEquals(true, gate.isCurrent(first))
        gate.cancel()
        assertEquals(false, gate.isCurrent(first))
        val second = gate.begin()
        assertEquals(false, gate.isCurrent(first))
        assertEquals(true, gate.isCurrent(second))
        gate.cancel()
        assertEquals(false, gate.isCurrent(second))
    }

    @Test
    fun concurrentCaptureIsRejectedAndProfileGatesAreIndependent() {
        val original = LocalVoiceSession()
        val first = original.begin()
        assertEquals(true, runCatching { original.begin() }.isFailure)
        val replacement = LocalVoiceSession()
        val second = replacement.begin()
        original.cancel()
        assertEquals(false, replacement.isCurrent(first))
        assertEquals(false, original.isCurrent(second))
        assertEquals(true, replacement.isCurrent(second))
    }

    @Test
    fun publicationRequiresEnabledForegroundAndCurrentPermission() {
        for (enabled in listOf(false, true)) {
            for (resumed in listOf(false, true)) {
                for (granted in listOf(false, true)) {
                    assertEquals(enabled && resumed && granted, localVoiceAllowed(enabled, resumed, granted))
                }
            }
        }
    }
}
