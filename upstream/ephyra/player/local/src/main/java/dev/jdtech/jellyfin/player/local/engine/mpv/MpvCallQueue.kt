package dev.jdtech.jellyfin.player.local.engine.mpv

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import timber.log.Timber

/**
 * CE (#460): runs the calls [MPVPlayer] makes into libmpv on a thread of their own, in the order
 * they were made.
 *
 * Every libmpv call that sets something or runs a command waits for mpv's core. When the core is
 * stuck (a decoder that never answers, a read on a dead connection), a call on the main thread
 * blocks it until Android reports an ANR: `onPause` pausing mpv, `surfaceChanged` passing the new
 * size, leaving the player. Here the main thread only hands the call over:
 * - [post] for a call nothing waits for. One thread, so the calls keep their order.
 * - [read] for a value: waits at most a timeout for it, and returns null after it, as libmpv does
 *   for a property it cannot read. Behind the calls posted before it, so it sees their effect.
 * - [runBounded] for a call that must be done before the caller goes on (the surface going away),
 *   but not at the cost of an ANR.
 * - [close] runs one last call (`destroy`) and takes no more.
 *
 * A call that throws is logged and dropped, so one failure does not stop the calls after it.
 */
internal class MpvCallQueue(name: String = "mpv-calls") {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, name).apply { isDaemon = true }
    }

    // Serialize admission with the final destroy call, never with native execution or a wait.
    private val admission = Any()
    private var closed = false // guarded by admission

    private val progress = MpvQueueProgress()

    /** Runs [block] on the mpv thread after every call posted before it. Returns at once. */
    fun post(block: () -> Unit) { tryPost(block) }

    /** True only when the executor accepted the call, not when native work completed. */
    fun tryPost(block: () -> Unit): Boolean = synchronized(admission) {
        if (closed) return@synchronized false
        try {
            executor.execute { runLogged(block) }
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    /**
     * Runs [block] on the mpv thread and waits up to [timeoutMs] for its result. Null when it takes
     * longer (the call still runs when mpv gets to it), when it fails or after [close].
     */
    fun <T> read(timeoutMs: Long = READ_TIMEOUT_MS, block: () -> T?): T? {
        // Still queue reads while stalled, but never wait again until a completion is observed.
        // Neither monitor is held across native execution, logging or Future.get.
        val (wait, future) = synchronized(admission) {
            if (closed) return null
            val snapshot = progress.snapshot()
            try {
                snapshot to executor.submit<T?> { runLogged(block) }
            } catch (_: RejectedExecutionException) {
                return null
            }
        }
        return try {
            future.get(if (wait.skipWait) 0L else timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            if (progress.recordTimeout(wait)) Timber.w("mpv did not answer within $timeoutMs ms")
            null
        } catch (_: InterruptedException) {
            // An interrupted caller abandons its wait, not the already accepted native operation.
            Thread.currentThread().interrupt()
            null
        } catch (e: Exception) {
            Timber.w(e, "mpv call failed")
            null
        }
    }

    /**
     * Runs [block] on the mpv thread and waits up to [timeoutMs] for it. Returns whether it was
     * done in time; if not, it still runs when mpv gets to it.
     */
    fun runBounded(timeoutMs: Long, block: () -> Unit): Boolean =
        read(timeoutMs) {
            block()
            true
        } == true

    /**
     * Runs [last] after every call posted before it, then stops the thread. Returns at once, and
     * every call made after it is ignored.
     */
    fun close(last: () -> Unit) {
        synchronized(admission) {
            if (closed) return
            closed = true
            try {
                executor.execute { runLogged(last) }
            } finally {
                executor.shutdown()
            }
        }
    }

    private fun <T> runLogged(block: () -> T?): T? =
        try {
            block()
        } catch (e: Exception) {
            Timber.w(e, "mpv call failed")
            null
        } finally {
            progress.completed()
        }

    companion object {
        /** How long the main thread waits for a property. */
        const val READ_TIMEOUT_MS = 1_000L
    }
}

/** Completion epochs prevent a late timeout from reinstating a stall after worker progress. */
internal class MpvQueueProgress {
    data class Wait internal constructor(val epoch: Long, val skipWait: Boolean)

    private var epoch = 0L
    private var stalled = false

    @Synchronized fun snapshot() = Wait(epoch, stalled)

    /** True once per unchanged completion epoch, and only for an actual waiting caller. */
    @Synchronized fun recordTimeout(wait: Wait): Boolean {
        if (wait.skipWait || wait.epoch != epoch || stalled) return false
        stalled = true
        return true
    }

    @Synchronized fun completed() {
        epoch++
        stalled = false
    }
}
