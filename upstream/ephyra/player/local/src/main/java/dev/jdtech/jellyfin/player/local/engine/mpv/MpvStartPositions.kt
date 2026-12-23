package dev.jdtech.jellyfin.player.local.engine.mpv

import java.util.IdentityHashMap

/**
 * mpv keeps a `loadfile` start option for the lifetime of its playlist entry (#1146). Opening it
 * again with Previous needs a seek to 0, even though its first open needed no seek. Entries are
 * keyed by the media item itself so inserting neighbours does not move their options, and two equal
 * media items can still be separate entries.
 */
internal class MpvStartPositions<T : Any> {
    private val starts = IdentityHashMap<T, Long>()

    fun remember(item: T, positionMs: Long) {
        starts[item] = positionMs.coerceAtLeast(0L)
    }

    fun needsSeek(item: T?, requestedPositionMs: Long): Boolean =
        requestedPositionMs.coerceAtLeast(0L) != (starts[item] ?: 0L)

    fun correctsRetainedStart(item: T?, requestedPositionMs: Long): Boolean =
        requestedPositionMs == 0L && (starts[item] ?: 0L) > 0L

    fun forget(item: T) {
        starts.remove(item)
    }

    fun clear() = starts.clear()
}
