package dev.jdtech.jellyfin.player.local.engine.exo

/**
 * Explicitly opted-in stereo PCM16 processing primitive. Not a renderer or output
 * capability detector. A caller must establish the decoded PCM path, and never
 * use it for an original-bitstream request. Off is bit-exact; changing modes
 * changes only future samples, not already emitted audio.
 *
 * Dialogue mode is mid/side centre emphasis, not speech isolation. Night mode is
 * static peak compression, not loudness normalization or a standardized DRC curve.
 */
internal enum class StereoEnhancement { OFF, NIGHT, CENTRE_EMPHASIS }

internal fun admittedStereoEnhancement(
    requested: StereoEnhancement,
    decodedPcm16: Boolean,
    channelCount: Int,
    originalBitstreamRequested: Boolean,
): StereoEnhancement =
    if (decodedPcm16 && channelCount == 2 && !originalBitstreamRequested) requested
    else StereoEnhancement.OFF

internal object StereoPcmEnhancement {
    private const val KNEE = 8192

    /**
     * Process complete interleaved L/R frames in-place. No allocation per frame,
     * no persistent gain, no change to sample count, sample rate or channel order.
     * The mode must be admitted by the caller before processing.
     */
    fun process(samples: ShortArray, offset: Int, count: Int, mode: StereoEnhancement) {
        require(offset >= 0 && count >= 0 && offset <= samples.size && count <= samples.size - offset)
        require(offset % 2 == 0 && count % 2 == 0)
        if (mode == StereoEnhancement.OFF) return
        val end = offset + count
        var i = offset
        while (i < end) {
            val left = samples[i].toInt()
            val right = samples[i + 1].toInt()
            when (mode) {
                StereoEnhancement.NIGHT -> {
                    // Linked gain preserves stereo balance and limits the louder channel.
                    val peak = maxOf(kotlin.math.abs(left), kotlin.math.abs(right))
                    if (peak > KNEE) {
                        val compressed = KNEE + (peak - KNEE) / 3
                        samples[i] = (left * compressed / peak).toShort()
                        samples[i + 1] = (right * compressed / peak).toShort()
                    }
                }
                StereoEnhancement.CENTRE_EMPHASIS -> {
                    // Equivalent to mid gain 1, side gain 1/2. Convex mixing cannot clip.
                    samples[i] = ((3 * left + right) / 4).toShort()
                    samples[i + 1] = ((left + 3 * right) / 4).toShort()
                }
                StereoEnhancement.OFF -> Unit
            }
            i += 2
        }
    }
}
