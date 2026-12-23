package dev.jdtech.jellyfin.player.local.engine.mpv

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class MpvStartPositionsTest {
    private val starts = MpvStartPositions<String>()
    private val first = "first"
    private val next = "next"

    @Test
    fun `a resumed item opens without a seek but Previous must seek it to zero`() {
        starts.remember(first, 378_542L)

        assertFalse(starts.needsSeek(first, 378_542L))
        assertFalse(starts.needsSeek(next, 0L))
        assertTrue(starts.needsSeek(first, 0L))
        // The start option stays on the entry on every subsequent visit too.
        assertTrue(starts.needsSeek(first, 0L))
    }

    @Test
    fun `a quality switch replaces the playlist and opens at the switch position`() {
        starts.remember(first, 378_542L)
        starts.clear()
        starts.remember(first, 338_542L)

        assertFalse(starts.needsSeek(first, 338_542L))
        assertFalse(starts.needsSeek(next, 0L))
        assertTrue(starts.needsSeek(first, 0L))
    }

    @Test
    fun `retry replaces an entry start option with the position of the error`() {
        starts.remember(first, 378_542L)
        starts.remember(first, 400_000L)

        assertFalse(starts.needsSeek(first, 400_000L))
        assertTrue(starts.needsSeek(first, 0L))
        starts.remember(first, 0L)
        assertFalse(starts.needsSeek(first, 0L))
    }

    @Test
    fun `a seek requested during loading overrides the entry start option`() {
        starts.remember(first, 378_542L)

        assertTrue(starts.needsSeek(first, 100_000L))
        assertTrue(starts.needsSeek(first, 0L))
        assertTrue(starts.needsSeek(next, 100_000L))
    }

    @Test
    fun `equal entries do not share options and a new playlist forgets them`() {
        val duplicate = first.toCharArray().concatToString()
        starts.remember(first, 378_542L)

        assertFalse(starts.needsSeek(duplicate, 0L))
        starts.clear()
        assertFalse(starts.needsSeek(first, 0L))
    }

    @Test
    fun `removing and readding the same item does not reuse the removed entry option`() {
        starts.remember(first, 378_542L)
        starts.forget(first)

        assertFalse(starts.needsSeek(first, 0L))
        assertFalse(starts.needsSeek(next, 0L))
    }

    @Test
    fun `only a seek back from a retained start needs the completion guard`() {
        starts.remember(first, 378_542L)
        assertTrue(starts.correctsRetainedStart(first, 0L))
        assertFalse(starts.correctsRetainedStart(first, 378_542L))
        assertFalse(starts.correctsRetainedStart(first, 100_000L))
        assertFalse(starts.correctsRetainedStart(next, 0L))
        assertFalse(starts.correctsRetainedStart(next, 100_000L))
    }

    @Test
    fun `an unset default position needs no seek on an entry without a start option`() {
        assertFalse(starts.needsSeek(first, Long.MIN_VALUE + 1))
    }
}
