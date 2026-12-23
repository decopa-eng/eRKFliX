package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalTrackControlsTest {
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
