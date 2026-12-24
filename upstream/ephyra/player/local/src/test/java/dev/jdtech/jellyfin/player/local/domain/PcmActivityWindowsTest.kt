package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class PcmActivityWindowsTest {
    @Test
    fun phaseOpposedStereoDoesNotCancelAndGapsAreNotSilence() {
        val accumulator = PcmActivityWindows(10000, 8000, 2)
        accumulator.add(ShortArray(1600) { if (it % 2 == 0) 16384 else -16384 }, 0)
        accumulator.add(ShortArray(1600), 100000)
        accumulator.add(ShortArray(1600) { -32768 }, 300000)
        val windows = accumulator.finish()
        assertEquals(listOf(0L, 100L, 300L), windows.map { it.startMs })
        assertEquals(0.5, windows[0].rms)
        assertEquals(0.5, windows[0].peak)
        assertEquals(0.0, windows[1].rms)
        assertEquals(0.0, windows[1].peak)
        assertEquals(1.0, windows[2].rms)
        assertEquals(1.0, windows[2].peak)
        assertFailsWith<IllegalArgumentException> { accumulator.add(ShortArray(1600), 300000) }
        assertFailsWith<IllegalArgumentException> { accumulator.add(ShortArray(3), 400000) }
    }

    @Test
    fun negativePrerollIsDiscardedWithoutShiftingMediaTimeline() {
        val accumulator = PcmActivityWindows(10000, 48000, 1)
        accumulator.add(ShortArray(1024) { 32767 }, -21333)
        accumulator.add(ShortArray(4800) { 8192 }, 0)
        val first = accumulator.finish().single()
        assertEquals(0L, first.startMs)
        assertEquals(0.25, first.rms)
        assertEquals(0.25, first.peak)
        val crossing = PcmActivityWindows(10000, 8000, 1)
        crossing.add(ShortArray(1200) { if (it < 400) 32767 else 8192 }, -50000)
        assertEquals(0.25, crossing.finish().single().rms)
        assertFailsWith<IllegalArgumentException> { crossing.add(ShortArray(800), -1000001) }
    }

    @Test
    fun incompleteWindowsStayAbsentUntilEnoughFramesArrive() {
        val accumulator = PcmActivityWindows(10000, 8000, 1)
        accumulator.add(ShortArray(400) { 8192 }, 0)
        assertTrue(accumulator.finish().isEmpty())
        accumulator.add(ShortArray(400) { 8192 }, 50000)
        assertEquals(0.25, accumulator.finish().single().rms)
    }
}
