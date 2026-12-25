package dev.jdtech.jellyfin.player.local.engine.exo

/**
 * Explicitly opted-in stereo PCM16 processing primitive. Not a renderer or output
 * capability detector. A caller must establish the decoded PCM path, and never
 * use it for an original-bitstream request. Off is bit-exact; changing modes
 * changes only future samples, not already emitted audio.
 *
 * Dialogue mode is mid/side centre emphasis, not speech isolation. Night mode is
 * linked peak compression with instant attack, 20ms hold and 150ms release time constant;
 * not loudness normalization or a standardized DRC curve.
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

internal class StereoPcmEnhancement(sampleRateHz: Int) {
    init { require(sampleRateHz in 8000..192000) }

    private val holdFrames = sampleRateHz / 50
    private val releaseCoefficient = -Math.expm1(-1.0 / (0.150 * sampleRateHz))
    private var gain = 1.0
    private var hold = 0
    private var previousMode = StereoEnhancement.OFF

    /** A new item, discontinuity or format change must not inherit old attenuation. */
    fun reset() {
        gain = 1.0
        hold = 0
        previousMode = StereoEnhancement.OFF
    }

    private companion object { const val KNEE = 8192 }

    /**
     * Process complete interleaved L/R frames in-place. No allocation per frame,
     * bounded stream-local gain state, no change to sample count, sample rate or channel order.
     * One instance belongs to one stream and sample rate; calls must be serialized.
     * The mode must be admitted by the caller before processing.
     */
    fun process(samples: ShortArray, offset: Int, count: Int, mode: StereoEnhancement) {
        require(offset >= 0 && count >= 0 && offset <= samples.size && count <= samples.size - offset)
        require(offset % 2 == 0 && count % 2 == 0)
        if (count == 0) return
        if (mode != previousMode) {
            reset()
            previousMode = mode
        }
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
                    val target = if (peak > KNEE) {
                        (KNEE + (peak - KNEE) / 3).toDouble() / peak
                    } else 1.0
                    if (target <= gain) {
                        gain = target
                        hold = holdFrames
                    } else if (hold > 0) {
                        hold--
                    } else {
                        gain = minOf(target, gain + (1.0 - gain) * releaseCoefficient)
                    }
                    samples[i] = (left * gain).toInt().toShort()
                    samples[i + 1] = (right * gain).toInt().toShort()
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
