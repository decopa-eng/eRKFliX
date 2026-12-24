package dev.jdtech.jellyfin.player.core.domain.models

/** User-confirmed session constant offset; scores are not probabilities. */
data class LocalSubtitleProposal(val delayMs: Long,val overlap: Double,val margin: Double) {
    init {
        require(delayMs in -5000L..5000L && delayMs % 100L == 0L)
        require(overlap.isFinite() && overlap in 0.62..1.0)
        require(margin.isFinite() && margin in 0.08..1.0)
    }
}
