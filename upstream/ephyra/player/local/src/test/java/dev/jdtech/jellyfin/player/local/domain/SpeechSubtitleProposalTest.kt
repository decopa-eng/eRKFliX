package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class SpeechSubtitleProposalTest {
    private val start = 120_000L
    private val duration = 40_000
    private val cues = listOf(
        ActivityInterval(4000, 4900), ActivityInterval(8200, 9600),
        ActivityInterval(14000, 14600), ActivityInterval(18100, 19700),
        ActivityInterval(27000, 28100), ActivityInterval(33500, 34200),
    ).map { ActivityInterval(start + it.startMs, start + it.endMs) }

    private fun frames(delay: Long = 0L) = List(duration / 32) { i ->
        val time = start + i * 32L
        val speech = cues.any { time + 16 >= it.startMs + delay && time + 16 < it.endMs + delay }
        SpeechDetectionFrame(time, if (speech) 0.95 else 0.05)
    }

    @Test
    fun recoversKnownOffsetsOnNonzeroMediaWindow() {
        for (offset in listOf(-1700, 0, 2300)) {
            val proposal = assertNotNull(SpeechSubtitleProposal.estimate(cues, frames(offset.toLong()), start, duration))
            assertEquals(offset, proposal.delayMs)
        }
    }

    @Test
    fun rejectsMissingDuplicateReorderedAndInvalidFrames() {
        val valid = frames()
        assertNull(SpeechSubtitleProposal.speechIntervals(valid.dropLast(1), start, duration))
        assertNull(SpeechSubtitleProposal.speechIntervals(valid.toMutableList().apply { this[4] = this[3] }, start, duration))
        assertNull(SpeechSubtitleProposal.speechIntervals(valid.reversed(), start, duration))
        assertNull(SpeechSubtitleProposal.speechIntervals(valid.toMutableList().apply { this[4] = this[4].copy(score = Double.NaN) }, start, duration))
        assertNull(SpeechSubtitleProposal.speechIntervals(valid.toMutableList().apply { this[4] = this[4].copy(score = 1.1) }, start, duration))
    }

    @Test
    fun rejectsSilenceAndContinuousSpeechAsAlignmentEvidence() {
        val valid = frames()
        assertNull(SpeechSubtitleProposal.estimate(cues, valid.map { it.copy(score = 0.0) }, start, duration))
        assertNull(SpeechSubtitleProposal.estimate(cues, valid.map { it.copy(score = 1.0) }, start, duration))
    }

    @Test
    fun shortNoiseBurstIsNotSpeechInterval() {
        val valid = frames().mapIndexed { i, f -> f.copy(score = if (i in 10..13 || i in 20..24) 0.9 else 0.0) }
        assertEquals(listOf(ActivityInterval(640, 800)), SpeechSubtitleProposal.speechIntervals(valid, start, duration))
    }

    @Test
    fun validatesWindowAndCueTimeline() {
        assertNull(SpeechSubtitleProposal.estimate(cues, frames(), start + 1, duration))
        assertNull(SpeechSubtitleProposal.estimate(cues, frames(), start, duration, 30_000))
        assertNull(SpeechSubtitleProposal.estimate(cues + ActivityInterval(-1, 100), frames(), start, duration))
        val expected = SpeechSubtitleProposal.estimate(cues, frames(), start, duration)
        assertNotNull(expected)
        assertEquals(expected, SpeechSubtitleProposal.estimate(
            cues + ActivityInterval(start - 1000, start + 100) + ActivityInterval(start + duration, start + duration + 1000),
            frames(), start, duration))
    }
}
