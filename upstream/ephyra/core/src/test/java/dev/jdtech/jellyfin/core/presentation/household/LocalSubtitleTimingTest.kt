package dev.jdtech.jellyfin.core.presentation.household

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSubtitleTimingTest {
    @Test
    fun signedDelayAndBoundsUseMicroseconds() {
        val timing = LocalSubtitleTiming()
        assertEquals(0L, timing.delayUs())
        assertEquals(250L, timing.setDelayMs(250))
        assertEquals(250_000L, timing.delayUs())
        assertEquals(-250L, timing.setDelayMs(-250))
        assertEquals(-250_000L, timing.delayUs())
        assertEquals(10_000L, timing.setDelayMs(Long.MAX_VALUE))
        assertEquals(-10_000L, timing.setDelayMs(Long.MIN_VALUE))
        timing.setDelayMs(0)
        assertEquals(0L, timing.delayUs())
        assertEquals(0L, LocalSubtitleTiming().delayUs())
    }

    @Test
    fun durationUnknownAndOverflowStayUnknown() {
        val timing = LocalSubtitleTiming()
        assertEquals(C.TIME_UNSET, timing.durationUs())
        timing.updateDurationMs(1500)
        assertEquals(1_500_000L, timing.durationUs())
        timing.updateDurationMs(Long.MAX_VALUE)
        assertEquals(C.TIME_UNSET, timing.durationUs())
        timing.updateDurationMs(C.TIME_UNSET)
        assertEquals(C.TIME_UNSET, timing.durationUs())
    }
}
