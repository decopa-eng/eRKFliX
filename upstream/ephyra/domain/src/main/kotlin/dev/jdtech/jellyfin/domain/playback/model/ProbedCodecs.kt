package dev.jdtech.jellyfin.domain.playback.model

/** The largest picture a Dolby Vision level allows. */
data class DolbyVisionLimit(val maxWidth: Int, val maxHeight: Int, val maxFramerate: Int)

/**
 * Result of the device's decoder probe, reduced to plain types so the profile assembly stays pure
 * and testable.
 */
data class ProbedCodecs(
    /** ffmpeg video codec name -> set of decoder profile names the device advertises. */
    val videoCodecProfiles: Map<String, Set<String>>,
    /** ffmpeg audio codec names the device can decode. */
    val audioCodecs: Set<String>,
    /** Dolby Vision profile number -> the highest level a decoder advertises for it. */
    val dolbyVisionProfiles: Map<Int, DolbyVisionLimit> = emptyMap(),
    /**
     * ffmpeg video codec name -> the highest level any decoder advertises for it, in any profile,
     * numbered as the server reports a stream's level: H.264 5.1 is 51, HEVC 5.1 is 153, AV1 is its
     * `seq_level_idx` (5.1 is 13). A codec without a known numbering has no entry (#1061).
     */
    val videoCodecLevels: Map<String, Int> = emptyMap(),
) {
    companion object {
        val EMPTY = ProbedCodecs(emptyMap(), emptySet())
    }
}

/**
 * What this device can decode at the moment a profile is built: the [probed] decoders and whether
 * the display currently accepts Dolby Vision ([displaySupportsDolbyVision]).
 */
data class DeviceDecoders(
    val probed: ProbedCodecs = ProbedCodecs.EMPTY,
    val displaySupportsDolbyVision: Boolean = false,
)
