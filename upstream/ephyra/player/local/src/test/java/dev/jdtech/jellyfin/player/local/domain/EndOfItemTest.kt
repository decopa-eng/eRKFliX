package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/** The rule of #477 on our own values; `mapping/EndOfItemTest` runs it on media3's reports. */
class EndOfItemTest {
    @Test
    fun `only a change from playing to paused, at the end and ready, is a new end`() {
        assertEquals(true, isNewEndOfItem(true, false, endOfMediaItem = true, ready = true))
    }

    @Test
    fun `anything else is not a new end`() {
        val others =
            listOf(
                listOf(false, false, true, true),
                listOf(true, true, true, true),
                listOf(true, false, false, true),
                listOf(true, false, true, false),
            )
        others.forEach { (was, now, end, ready) ->
            assertEquals(false, isNewEndOfItem(was, now, end, ready), "$was $now $end $ready")
        }
    }
}
