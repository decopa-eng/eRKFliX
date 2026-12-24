package dev.jdtech.jellyfin.player.local.domain

/** Bounded mono PCM16 at 16 kHz. No mixing, resampling, padding or persisted audio. */
internal class PcmSpeechInput(val durationMs: Int) {
    init { require(durationMs in 10_000..60_000 && durationMs % 100 == 0) }
    private val pcm = ShortArray(durationMs * 16)
    private var previousEnd: Long? = null
    private var written = 0
    private var valid = true

    fun add(samples: ShortArray, presentationUs: Long) {
        if (!valid) return
        if (presentationUs !in -1_000_000L..(durationMs.toLong() * 1000 + 1_000_000) ||
            samples.isEmpty() || samples.size > 16_000) {
            valid = false
            return
        }
        val scaled = presentationUs * 16_000
        val first = if (scaled < 0) (scaled - 500_000) / 1_000_000 else (scaled + 500_000) / 1_000_000
        val previous = previousEnd
        val start = if (previous != null && kotlin.math.abs(first - previous) <= 1) previous else first
        if (previous != null && start < previous) {
            valid = false
            return
        }
        val from = maxOf(0L, -start).coerceAtMost(samples.size.toLong()).toInt()
        val end = minOf(samples.size.toLong(), pcm.size.toLong() - start).coerceAtLeast(0L).toInt()
        if (from < end) {
            if (start + from != written.toLong()) {
                valid = false
                return
            }
            samples.copyInto(pcm, written, from, end)
            written += end - from
        }
        previousEnd = start + samples.size
    }

    /** Caller must also require successful selected-track decode before consumption. */
    fun finish(): ShortArray? = if (valid && written == pcm.size) pcm.copyOf() else null

    fun clear() {
        pcm.fill(0)
        valid = false
        written = 0
    }
}
