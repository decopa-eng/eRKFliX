package dev.jdtech.jellyfin.player.local.engine.mpv

/** A different item starts at its own requested position, never the pending resume of the last. */
internal fun pendingSeekOnItemChange(
    pendingPositionMs: Long,
    requestedPositionMs: Long?,
    targetExists: Boolean,
): Long = if (targetExists) requestedPositionMs ?: 0L else pendingPositionMs
