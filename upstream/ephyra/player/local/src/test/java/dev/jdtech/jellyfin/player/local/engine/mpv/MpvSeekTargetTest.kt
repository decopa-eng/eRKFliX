package dev.jdtech.jellyfin.player.local.engine.mpv

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class MpvSeekTargetTest {
    @Test
    fun `Next during a pending resume starts the destination at zero`() {
        assertEquals(0L, pendingSeekOnItemChange(120_000L, null, targetExists = true))
    }

    @Test
    fun `an explicit position belongs to the destination item`() {
        assertEquals(45_000L, pendingSeekOnItemChange(120_000L, 45_000L, targetExists = true))
    }

    @Test
    fun `a seek outside the playlist leaves the pending resume alone`() {
        assertEquals(120_000L, pendingSeekOnItemChange(120_000L, null, targetExists = false))
        assertEquals(120_000L, pendingSeekOnItemChange(120_000L, 45_000L, targetExists = false))
    }
}
