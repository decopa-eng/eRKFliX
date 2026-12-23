package dev.jdtech.jellyfin.player.local.engine.mpv

/** A corrective seek must finish even while paused, when the playback stall watch is inactive. */
internal class MpvSeekCompletion<T : Any>(private val timeoutMs: Long = MpvStallWatch.GIVE_UP_MS) {
    private var startedMs: Long? = null
    private var pendingTargetMs = 0L
    private var retryTargetMs: Long? = null
    private var pendingItem: T? = null
    private var retryItem: T? = null

    fun awaitRestart(nowMs: Long, item: T?) {
        startedMs = nowMs
        pendingTargetMs = 0L
        pendingItem = item
    }

    fun supersede(nowMs: Long, positionMs: Long): Boolean {
        if (startedMs == null) return false
        startedMs = nowMs
        pendingTargetMs = positionMs
        return true
    }

    fun clear() {
        startedMs = null
    }

    fun newLoad() {
        clear()
        retryTargetMs = null
        pendingItem = null
        retryItem = null
    }

    fun stop(forgetRecovery: () -> Unit) {
        if (hasRetryTarget) forgetRecovery()
        newLoad()
    }

    fun retryPositionMs(currentPositionMs: Long): Long = retryTargetMs ?: currentPositionMs

    val hasRetryTarget: Boolean
        get() = retryTargetMs != null

    fun overrideRetryPosition(positionMs: Long) {
        if (hasRetryTarget) retryTargetMs = positionMs
    }

    fun retryIndex(items: List<T>, standardIndex: Int?): Int? =
        if (retryTargetMs == null) standardIndex
        else items.indexOfFirst { it === retryItem }.takeIf { it >= 0 }

    fun timedOut(nowMs: Long): Boolean {
        val started = startedMs ?: return false
        if (nowMs - started < timeoutMs) return false
        clear()
        retryTargetMs = pendingTargetMs
        retryItem = pendingItem
        return true
    }
}
