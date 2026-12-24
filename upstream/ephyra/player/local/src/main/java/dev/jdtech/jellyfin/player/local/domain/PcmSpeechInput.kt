package dev.jdtech.jellyfin.player.local.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Bounded contiguous PCM16 analysis input. 16/48 kHz, mono/stereo only.
 * Stereo is averaged; phase cancellation is possible, never infer missing samples.
 */
internal class PcmSpeechInput(
    val durationMs: Int,
    val sampleRate: Int = 16_000,
    val channels: Int = 1,
) {
    init {
        require(durationMs in 10_000..60_000 && durationMs % 100 == 0)
        require(sampleRate in setOf(16_000, 48_000) && channels in 1..2)
    }
    private val pcm = ShortArray(durationMs * (sampleRate / 1000))
    private var previousEnd: Long? = null
    private var written = 0
    private var valid = true

    fun add(samples: ShortArray, presentationUs: Long) {
        if (!valid) return
        if (presentationUs !in -1_000_000L..(durationMs.toLong() * 1000 + 1_000_000) ||
            samples.isEmpty() || samples.size % channels != 0 || samples.size > sampleRate * channels) {
            valid = false
            return
        }
        val frames = samples.size / channels
        val scaled = presentationUs * sampleRate
        val first = if (scaled < 0) (scaled - 500_000) / 1_000_000 else (scaled + 500_000) / 1_000_000
        val previous = previousEnd
        val start = if (previous != null && abs(first - previous) <= 1) previous else first
        if (previous != null && start < previous) {
            valid = false
            return
        }
        val from = maxOf(0L, -start).coerceAtMost(frames.toLong()).toInt()
        val end = minOf(frames.toLong(), pcm.size.toLong() - start).coerceAtLeast(0L).toInt()
        if (from < end) {
            if (start + from != written.toLong()) {
                valid = false
                return
            }
            if (channels == 1) {
                samples.copyInto(pcm, written, from, end)
                written += end - from
            } else {
                for (i in from until end) {
                    pcm[written++] = ((samples[i * 2].toInt() + samples[i * 2 + 1].toInt()) / 2).toShort()
                }
            }
        }
        previousEnd = start + frames
    }

    /** Caller must require successful decode. This CPU work belongs off the UI thread.
     * 48k -> 16k centered low-pass FIR, factor three. At edges use only available
     * input and normalize truncated weights, not zero-padding or extrapolation.
     * Source time grid is unchanged; other rates/layouts are rejected.
     */
    fun finish(): ShortArray? {
        if (!valid || written != pcm.size) return null
        if (sampleRate == 16_000) return pcm.copyOf()
        val half = 48
        val cutoff = 6_500.0 / 48_000.0
        val weights = DoubleArray(half * 2 + 1) { i ->
            val k = i - half
            val sinc = if (k == 0) 2 * cutoff else sin(2 * PI * cutoff * k) / (PI * k)
            sinc * (0.5 + 0.5 * cos(PI * k / half))
        }
        val fullWeight = weights.sum()
        return ShortArray(durationMs * 16) { i ->
            val at = i * 3
            var sum = 0.0
            var weight = 0.0
            val first = maxOf(-half, -at)
            val last = minOf(half, pcm.lastIndex - at)
            for (k in first..last) {
                val w = weights[k + half]
                sum += pcm[at + k] * w
                if (first != -half || last != half) weight += w
            }
            val normalizer = if (first == -half && last == half) fullWeight else weight
            require(abs(normalizer) > 0.01)
            (sum / normalizer).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    fun clear() {
        pcm.fill(0)
        valid = false
        written = 0
    }
}
