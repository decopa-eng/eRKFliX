package dev.jdtech.jellyfin.core.presentation.household

/** A terminal local playback failure cannot be reversed by a delayed renderer callback. */
internal enum class LocalRenderFailure { FIRST_FRAME_TIMEOUT, PLAYER_ERROR, SETUP_ERROR }

internal data class LocalRenderState private constructor(
    val canRecord: Boolean,
    val failure: LocalRenderFailure?,
) {
    fun firstFrame(): LocalRenderState = if (failure != null) this else RENDERED
    fun fail(reason: LocalRenderFailure): LocalRenderState =
        if (failure != null) this else LocalRenderState(false, reason)

    companion object {
        val AWAITING = LocalRenderState(false, null)
        private val RENDERED = LocalRenderState(true, null)
    }
}
