package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class SubtitleDriftAlignmentTest {
    private fun anchor(time: Long, delay: Int, overlap: Double = 0.9, margin: Double = 0.2) =
        SubtitleDelayAnchor(time, SubtitleAlignment(delay, overlap, margin))

    @Test
    fun positiveDriftCorrectsOnlyWithinMeasuredSpan() {
        val result = assertNotNull(SubtitleDriftAlignment.estimate(
            listOf(anchor(60_000, 1000), anchor(180_000, 1600), anchor(300_000, 2200))))
        assertEquals(5000.0, result.driftPpm, 0.00001)
        assertEquals(181_600L, result.correctedTimeMs(180_000))
        assertNull(result.correctedTimeMs(59_999))
        assertNull(result.correctedTimeMs(300_001))
    }

    @Test
    fun negativeDriftAndUnsortedInput() {
        val result = assertNotNull(SubtitleDriftAlignment.estimate(
            listOf(anchor(300_000, -1400), anchor(60_000, -200), anchor(180_000, -800))))
        assertEquals(-5000.0, result.driftPpm, 0.00001)
        assertEquals(179_200L, result.correctedTimeMs(180_000))
    }

    @Test
    fun constantAndTinyDriftAreNotProposed() {
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 900), anchor(180_000, 900), anchor(300_000, 900))))
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 900), anchor(180_000, 1000), anchor(300_000, 1100))))
    }

    @Test
    fun conflictingAndExcessiveDriftAreRejected() {
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 1000), anchor(180_000, 0), anchor(300_000, 2200))))
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 0), anchor(180_000, 2400), anchor(300_000, 4800))))
    }

    @Test
    fun invalidConfidenceAndClusteredAnchorsAreRejected() {
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 0), anchor(180_000, 600, margin = 0.01), anchor(300_000, 1200))))
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 0), anchor(70_000, 100), anchor(300_000, 1200))))
        assertNull(SubtitleDriftAlignment.estimate(listOf(anchor(60_000, 0), anchor(180_000, 600, overlap = Double.NaN), anchor(300_000, 1200))))
    }
}
