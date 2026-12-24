package dev.jdtech.jellyfin.player.local.domain

import kotlin.math.sqrt

/** Signal-level measurements, not speech probabilities. Windows without sufficient coverage are absent. */
internal data class PcmWindow(val startMs: Long, val rms: Double, val peak: Double)

/** Bounded, timestamp-based PCM16 measurement. Average channel energy, not a phase-cancelling downmix. */
internal class PcmActivityWindows(private val durationMs: Int, private val sampleRate: Int, private val channels: Int) {
    init {
        require(durationMs in 10_000..60_000 && durationMs % 100 == 0)
        require(sampleRate in 8_000..192_000 && channels in 1..8)
    }
    private val bins = durationMs / 100
    private val frames = IntArray(bins)
    private val energy = DoubleArray(bins)
    private val peaks = IntArray(bins)
    private var previousEndFrame: Long? = null
    private val maxFrame = durationMs.toLong() * sampleRate / 1000
    private val expected = sampleRate / 10

    /** Samples must contain complete interleaved frames; timestamps refer to the first sample frame. */
    fun add(samples: ShortArray, presentationUs: Long) {
        require(presentationUs in -1_000_000L..(durationMs.toLong() * 1000 + 1_000_000))
        require(samples.size % channels == 0 && samples.size / channels <= sampleRate)
        // Round signed timestamps symmetrically, retaining the media timeline.
        val scaled = presentationUs * sampleRate
        val first = if (scaled < 0) (scaled - 500_000) / 1_000_000
            else (scaled + 500_000) / 1_000_000
        val previous = previousEndFrame
        // Allow at most one frame of rounding jitter, never count overlapping audio twice.
        val start = if (previous != null && kotlin.math.abs(first - previous) <= 1) previous else first
        require(previous == null || start >= previous)
        for (f in 0 until samples.size / channels) {
            val frame = start + f
            if (frame < 0) continue // Discard actual pre-zero PCM, never shift or pad.
            if (frame >= maxFrame) break
            val bin = (frame * 10 / sampleRate).toInt()
            var sum = 0.0
            var peak = 0
            for (c in 0 until channels) {
                val sample = samples[f * channels + c].toInt()
                sum += sample.toDouble() * sample
                peak = maxOf(peak, kotlin.math.abs(sample))
            }
            energy[bin] += sum / channels
            peaks[bin] = maxOf(peaks[bin], peak)
            frames[bin]++
        }
        previousEndFrame = start + samples.size / channels
    }

    fun finish(): List<PcmWindow> = frames.indices.mapNotNull { i ->
        if (frames[i] < expected * 0.9) null else PcmWindow(
            i * 100L, sqrt(energy[i] / frames[i]) / 32768.0, peaks[i] / 32768.0,
        )
    }
}
