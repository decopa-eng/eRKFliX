package dev.jdtech.jellyfin.domain.playback.rule

/** Exact encoded stream types; core and lossless/object formats are not interchangeable. */
enum class EncodedAudio {
    AC3, EAC3, EAC3_JOC, TRUEHD, TRUEHD_ATMOS, DTS, DTS_HD_MA, DTS_X,
}

enum class EncodedRoute { HDMI, ARC, EARC, OTHER, UNKNOWN }
enum class AudioOutputDecision { BLOCK, CANDIDATE_UNVERIFIED, VERIFIED_ORIGINAL }

data class OriginalAudioRequest(
    val source: EncodedAudio,
    val selected: EncodedAudio?,
    val route: EncodedRoute,
    val advertised: Set<EncodedAudio>,
    val audioTranscoded: Boolean?,
    val processingEnabled: Boolean,
    val outputSpeed: Float,
    val receiverObserved: EncodedAudio? = null,
)

/**
 * Strict original-audio mode. A decoder capability or a server Direct Play response is not
 * output evidence. The receiver observation must be fresh and bound to this playback/route
 * by the eventual hardware adapter; this rule cannot obtain that observation.
 */
fun decideOriginalAudio(request: OriginalAudioRequest): AudioOutputDecision {
    if (request.selected != request.source || request.audioTranscoded != false ||
        request.processingEnabled || request.outputSpeed != 1f ||
        request.route == EncodedRoute.OTHER || request.route == EncodedRoute.UNKNOWN ||
        request.source !in request.advertised
    ) return AudioOutputDecision.BLOCK

    // Ordinary ARC is conservatively limited to lossy formats; don't claim lossless support.
    if (request.route == EncodedRoute.ARC &&
        request.source in setOf(EncodedAudio.TRUEHD, EncodedAudio.TRUEHD_ATMOS, EncodedAudio.DTS_HD_MA, EncodedAudio.DTS_X)
    ) return AudioOutputDecision.BLOCK

    return when (request.receiverObserved) {
        null -> AudioOutputDecision.CANDIDATE_UNVERIFIED
        request.source -> AudioOutputDecision.VERIFIED_ORIGINAL
        else -> AudioOutputDecision.BLOCK
    }
}
