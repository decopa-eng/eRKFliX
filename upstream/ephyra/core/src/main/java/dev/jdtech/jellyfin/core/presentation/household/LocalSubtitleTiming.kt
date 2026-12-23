package dev.jdtech.jellyfin.core.presentation.household

import androidx.media3.common.C
import java.util.concurrent.atomic.AtomicLong

/** A session-scoped thread-safe bridge; renderer callbacks run off the UI thread. */
internal class LocalSubtitleTiming {
    private val delay = AtomicLong(0)
    private val duration = AtomicLong(C.TIME_UNSET)

    fun delayUs(): Long = delay.get()
    fun durationUs(): Long = duration.get()

    fun setDelayMs(value: Long): Long {
        val bounded = value.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        delay.set(bounded * 1000)
        return bounded
    }

    fun updateDurationMs(value: Long) {
        duration.set(if (value >= 0 && value <= Long.MAX_VALUE / 1000) value * 1000 else C.TIME_UNSET)
    }

    companion object {
        const val MAX_DELAY_MS = 10_000L
        const val STEP_MS = 250L
    }
}
