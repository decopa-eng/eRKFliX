package dev.jdtech.jellyfin.domain.playback.rule

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/** Unit tests for [playbackStopReport]: which stop an item that is left gets (#461). */
class PlaybackStopReportTest {

    @Test
    fun `a loaded item reports its position and percentage`() {
        assertEquals(
            PlaybackStopReport(positionTicks = 8_639L * 10000, playedPercentage = 0),
            playbackStopReport(positionMs = 8_639L, durationMs = 4_466_294L, startSent = true),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = 2_000_000L * 10000, playedPercentage = 50),
            playbackStopReport(positionMs = 2_000_000L, durationMs = 4_000_000L, startSent = true),
        )
    }

    @Test
    fun `a loaded item reports even if this snapshot did not send the start`() {
        // Unchanged from before #461: a known duration always gets its stop.
        assertEquals(
            PlaybackStopReport(positionTicks = 0L, playedPercentage = 0),
            playbackStopReport(positionMs = 0L, durationMs = 4_466_462L, startSent = false),
        )
    }

    @Test
    fun `an item left while loading after its start reports the start position without a percentage`() {
        assertEquals(
            PlaybackStopReport(positionTicks = 38_461_200_000L, playedPercentage = null),
            playbackStopReport(positionMs = 3_846_120L, durationMs = null, startSent = true),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = 0L, playedPercentage = null),
            playbackStopReport(positionMs = 0L, durationMs = null, startSent = true),
        )
    }

    @Test
    fun `an item left while loading before its start owes no stop`() {
        assertNull(playbackStopReport(positionMs = 0L, durationMs = null, startSent = false))
        assertNull(playbackStopReport(positionMs = 5_000L, durationMs = 0L, startSent = false))
    }

    @Test
    fun `an item left from its closing outro reports the end of the item`() {
        // #616: an outro that starts at 80 %, skipped at once, still counts as watched.
        assertEquals(
            PlaybackStopReport(positionTicks = 1_500_000L * 10000, playedPercentage = 100),
            playbackStopReport(
                positionMs = 1_200_000L,
                durationMs = 1_500_000L,
                startSent = true,
                finished = true,
            ),
        )
    }

    @Test
    fun `a finished item without a known duration reports as any other`() {
        assertEquals(
            PlaybackStopReport(positionTicks = 30_000L * 10000, playedPercentage = null),
            playbackStopReport(
                positionMs = 30_000L,
                durationMs = null,
                startSent = true,
                finished = true,
            ),
        )
    }

    @Test
    fun `without the clamp a position past the end is more than a hundred percent`() {
        // The local player's stop, as it was before step 14 of #970.
        assertEquals(
            PlaybackStopReport(positionTicks = 130_000L * 10000, playedPercentage = 108),
            playbackStopReport(positionMs = 130_000L, durationMs = 120_000L, startSent = true),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = -1_000L * 10000, playedPercentage = 0),
            playbackStopReport(positionMs = -1_000L, durationMs = 120_000L, startSent = true),
        )
    }

    @Test
    fun `with the clamp the percentage stays within 0 and 100, and the position as it is`() {
        // Cast's stop (#626): the position is reported as the receiver gave it.
        assertEquals(
            PlaybackStopReport(positionTicks = 130_000L * 10000, playedPercentage = 100),
            playbackStopReport(
                positionMs = 130_000L,
                durationMs = 120_000L,
                startSent = true,
                clampPercentage = true,
            ),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = -60_000L * 10000, playedPercentage = 0),
            playbackStopReport(
                positionMs = -60_000L,
                durationMs = 120_000L,
                startSent = true,
                clampPercentage = true,
            ),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = 50_000L * 10000, playedPercentage = 41),
            playbackStopReport(
                positionMs = 50_000L,
                durationMs = 120_000L,
                startSent = true,
                clampPercentage = true,
            ),
        )
        assertEquals(
            PlaybackStopReport(positionTicks = 30_000L * 10000, playedPercentage = null),
            playbackStopReport(
                positionMs = 30_000L,
                durationMs = null,
                startSent = true,
                clampPercentage = true,
            ),
        )
    }
}
