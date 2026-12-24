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
}
