package dev.jdtech.jellyfin.core.presentation.household

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@OptIn(UnstableApi::class)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class LocalSubtitlePreferenceTest {
    @Test
    fun turkishPreferencePreservesExistingAudioPreference() {
        val original = TrackSelectionParameters.DEFAULT.buildUpon()
            .setPreferredAudioLanguage("en")
            .build()
        val updated = localTurkishSubtitlePreference(original, false)
        assertEquals(1, updated.preferredTextLanguages.size)
        // Media3 may normalize the ISO 639 language tag to its three-letter form.
        assertTrue(updated.preferredTextLanguages.single() in setOf("tr", "tur"))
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
