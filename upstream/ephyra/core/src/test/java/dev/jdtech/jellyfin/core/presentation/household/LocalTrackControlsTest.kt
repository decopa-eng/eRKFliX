package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class LocalTrackControlsTest {
    @Test
    fun turkishAudioMatchesLanguageTagsNotDescriptiveLabels() {
        for (tag in listOf("tr", "tur", "TR", "tr-TR", "tur-Latn")) {
            assertTrue(isLocalTurkishAudioTag(tag))
        }
        for (tag in listOf(null, "", "und", "en", "Turkish", "Türkçe", "trailer", "en-TR")) {
            assertFalse(isLocalTurkishAudioTag(tag))
        }
    }

    @Test
    fun labelsIncludeStableOrdinalAndKnownMetadata() {
        assertEquals("2 · tr · Turkish · audio/mp4a-latm · 2 ch",
            localTrackTitle(2, "tr", "Turkish", "audio/mp4a-latm", 2))
        assertEquals("1", localTrackTitle(1, "und", " ", null, -1))
    }

    @Test
    fun unsafeControlCharactersAndOversizedLabelsAreBounded() {
        assertEquals("3 · Turkish", localTrackTitle(3, null, "Tur\u0000kish", null, 0))
        assertEquals("1 · " + "a".repeat(80), localTrackTitle(1, null, "a".repeat(200), null, 0))
    }
}
