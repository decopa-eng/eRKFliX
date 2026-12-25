package dev.jdtech.jellyfin.player.local.domain

internal data class LocalVideoGeometry(val width: Int, val height: Int, val pixelRatio: Float)
internal data class LocalSelectedVideo(val geometry: LocalVideoGeometry, val frameRate: Float)

internal data class LocalDisplayEvidence(val frameRate: Float?, val resolution: DisplayResolution?)

/** A stale selected track must never renew a display request after playback stops or errors. */
internal fun displayPlaybackEligible(hasMedia: Boolean, idleOrEnded: Boolean, videoDisabled: Boolean, hasError: Boolean): Boolean =
    hasMedia && !idleOrEnded && !videoDisabled && !hasError

internal fun localDisplayEvidence(selected: List<LocalSelectedVideo>, size: LocalVideoGeometry): LocalDisplayEvidence {
    val rate = unambiguousSelectedFrameRate(selected.map { it.frameRate })
    val resolution = exactDisplayResolution(size.width, size.height, size.pixelRatio)
        ?.takeIf { dimensions -> selected.isNotEmpty() && selected.all {
            it.geometry.width == dimensions.width && it.geometry.height == dimensions.height && it.geometry.pixelRatio == 1f
        } }
    return LocalDisplayEvidence(rate, resolution)
}

/** Owns a foreground lease, never permits late events to reattach after close. */
internal class LocalDisplayLifetime(
    private val attach: () -> Unit,
    private val detach: () -> Unit,
    private val update: () -> Unit,
) {
    private var active = false
    private var closed = false

    fun foreground(value: Boolean) {
        if (closed || active == value) return
        if (value) {
            active = true
            attach()
            update()
        } else {
            active = false
            detach()
        }
    }

    fun changed() {
        if (active && !closed) update()
    }

    fun close() {
        if (closed) return
        closed = true
        val wasActive = active
        active = false
        if (wasActive) detach()
    }
}
