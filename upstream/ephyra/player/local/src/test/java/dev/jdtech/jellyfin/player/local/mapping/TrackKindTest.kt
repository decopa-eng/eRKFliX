package dev.jdtech.jellyfin.player.local.mapping

import androidx.media3.common.C
import dev.jdtech.jellyfin.application.playback.service.TrackKind
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/**
 * #970 (step 16): the track choice names its own kinds of track; the player maps them to media3's
 * track types, and the saved choices keep the media3 numbers they were saved with.
 */
class TrackKindTest {
    @Test
    fun `each kind is media3's track type, both ways`() {
        assertEquals(C.TRACK_TYPE_AUDIO, TrackKind.AUDIO.trackType)
        assertEquals(C.TRACK_TYPE_TEXT, TrackKind.SUBTITLE.trackType)
        for (kind in TrackKind.entries) assertEquals(kind, trackKindOf(kind.trackType))
        assertNull(trackKindOf(C.TRACK_TYPE_VIDEO))
    }

    @Test
    fun `a saved choice keeps the media3 number it was saved with`() {
        // The rows in the database were written with C.TRACK_TYPE_AUDIO and C.TRACK_TYPE_TEXT.
        for (kind in TrackKind.entries) assertEquals(kind.trackType, kind.storedType)
    }
}
