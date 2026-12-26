package dev.jdtech.jellyfin.player.local.engine.mpv

import kotlin.math.abs

/**
 * Experimental local-file offset ownership. Requests originate on the player thread.
 * Native writes/readback run on its existing serialized queue; a new load or newer
 * request invalidates queued work and late delivery. Not an output-timing measurement.
 */
internal class MpvAudioDelayPreview(private val queue: MpvCallQueue) {
    @Volatile private var generation = 0L

    fun request(
        paths: Set<String>, delayMs: Int,
        nativePath: () -> String?, nativeCount: () -> Int?, format: () -> String?,
        set: (Double) -> Unit, read: () -> Double?,
        deliver: (() -> Unit) -> Unit, result: (Int?) -> Unit,
    ): Boolean {
        if (delayMs !in -1000..1000 || paths.isEmpty() || paths.any { it.isBlank() }) return false
        val ticket = ++generation
        queue.post {
            if (ticket != generation) return@post
            val value = try {
                val eligible = nativeCount() == 1 && nativePath() in paths && format() in PCM_FORMATS
                if (ticket != generation) return@post
                if (eligible) {
                    val seconds = delayMs / 1000.0
                    set(seconds)
                    read()?.takeIf { it.isFinite() && abs(it - seconds) < 0.0005 }?.let { delayMs }
                } else null
            } catch (_: Exception) {
                null
            }
            deliver { if (ticket == generation) result(value) }
        }
        return true
    }

    fun reset(zero: () -> Unit) {
        ++generation
        queue.post(zero)
    }

    private companion object {
        // Exact PCM sample formats only, not guessed from codec name or output device.
        val PCM_FORMATS = setOf("u8", "s16", "s32", "float", "double", "s64")
    }
}
