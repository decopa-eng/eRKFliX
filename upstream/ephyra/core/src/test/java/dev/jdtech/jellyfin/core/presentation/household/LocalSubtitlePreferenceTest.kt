package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(UnstableApi::class)
class LocalSubtitlePreferenceTest {
    @Test
    fun turkishPreferencePreservesExistingAudioPreference() {
        val original = TrackSelectionParameters.DEFAULT.buildUpon()
            .setPreferredAudioLanguage("en")
            .build()
        val updated = localTurkishSubtitlePreference(original, false)
        assertEquals(listOf("tr"), updated.preferredTextLanguages)
        assertEquals(original.preferredAudioLanguages, updated.preferredAudioLanguages)
    }

    @Test
    fun explicitSidecarDoesNotChangeSelectionPolicy() {
        val original = TrackSelectionParameters.DEFAULT.buildUpon()
            .setPreferredTextLanguage("en")
            .build()
        assertSame(original, localTurkishSubtitlePreference(original, true))
    }
}
