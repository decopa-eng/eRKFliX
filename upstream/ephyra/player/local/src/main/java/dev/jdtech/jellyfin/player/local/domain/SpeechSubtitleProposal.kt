package dev.jdtech.jellyfin.player.local.domain

/** One complete 32 ms, 16 kHz detector frame on the original media timeline.
 * Score is the detector output, not a calibrated probability of correct alignment.
 */
internal data class SpeechDetectionFrame(val startMs: Long, val score: Double)

/** Converts contiguous detector frames into speech intervals and a bounded delay proposal.
 * Does not decode, run a model, choose a track, or modify playback/subtitles.
 * Missing/duplicate/reordered frames invalidate the entire window; no inferred silence.
 */
internal object SpeechSubtitleProposal {
    private const val FRAME_MS = 32L
    private const val MIN_SPEECH_FRAMES = 5

    fun speechIntervals(
        frames: List<SpeechDetectionFrame>,
        startMs: Long,
        windowMs: Int,
    ): List<ActivityInterval>? {
        if (startMs !in 0L..43_200_000L || startMs % 100L != 0L ||
            windowMs !in 10_000..60_000 || windowMs % 100 != 0 ||
            startMs + windowMs > 43_200_000L) return null
        val expected = (windowMs / FRAME_MS).toInt()
        if (frames.size != expected) return null
        val intervals = mutableListOf<ActivityInterval>()
        var first = -1
        fun finish(end: Int) {
            if (first >= 0 && end - first >= MIN_SPEECH_FRAMES) {
                intervals += ActivityInterval(first * FRAME_MS, end * FRAME_MS)
            }
            first = -1
        }
        for ((index, frame) in frames.withIndex()) {
            if (frame.startMs != startMs + index * FRAME_MS ||
                !frame.score.isFinite() || frame.score !in 0.0..1.0) return null
            if (frame.score >= 0.5) {
                if (first < 0) first = index
            } else finish(index)
        }
        finish(expected)
        return intervals
    }

    /** Absolute subtitle intervals -> relative scoring window. Require explicit original
     * timeline, reject boundary-clipped cues rather than fabricate their missing duration.
     */
    fun estimate(
        subtitles: List<ActivityInterval>,
        frames: List<SpeechDetectionFrame>,
        startMs: Long,
        windowMs: Int,
        maxShiftMs: Int = 5_000,
    ): SubtitleAlignment? {
        val speech = speechIntervals(frames, startMs, windowMs) ?: return null
        if (subtitles.size > 5_000 || maxShiftMs !in 500..30_000 || maxShiftMs % 100 != 0 ||
            maxShiftMs * 2 >= windowMs) return null
        val endMs = startMs + windowMs
        val relative = ArrayList<ActivityInterval>()
        for (cue in subtitles) {
            if (cue.startMs < 0L || cue.endMs <= cue.startMs) return null
            if (cue.endMs <= startMs || cue.startMs >= endMs) continue
            if (cue.startMs < startMs || cue.endMs > endMs) continue
            relative += ActivityInterval(cue.startMs - startMs, cue.endMs - startMs)
        }
        return SubtitleActivityAlignment.estimate(relative, speech, windowMs, maxShiftMs)
    }
}
