package dev.jdtech.jellyfin.player.local.domain

import android.view.Display
import android.view.Window
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import java.lang.ref.WeakReference
import timber.log.Timber

data class DisplayModeCandidate(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float,
) {
    constructor(
        mode: Display.Mode,
    ) : this(mode.modeId, mode.physicalWidth, mode.physicalHeight, mode.refreshRate)
}

class DisplayRefreshRateManager(private val settings: PlayerSettings) {
    private var attachedWindow: WeakReference<Window>? = null
    private var lease = DisplayModePreferenceLease()

    // All calls originate from the player/UI main thread. A replacement
    // window gets a fresh lease; a late disposal of the old window is ignored.
    fun attachWindow(window: Window) {
        if (attachedWindow?.get() === window) return
        detachWindow()
        attachedWindow = WeakReference(window)
        lease = DisplayModePreferenceLease()
    }

    fun detachWindow(expected: Window? = null): Boolean {
        if (expected != null && attachedWindow?.get() !== expected) return false
        reset()
        attachedWindow = null
        return true
    }

    fun onMediaItemTransition() = reset()

    fun onVideoFrameRateDetected(frameRate: Float?) {
        val window = attachedWindow?.get() ?: return
        if (!settings.matchRefreshRate || frameRate == null || !frameRate.isFinite() || frameRate <= 0f) {
            reset()
            return
        }
        // Do not guess the default display when this window is not attached,
        // e.g. during an external-display or Activity transition.
        val display = window.decorView.display
        if (display == null) {
            reset()
            return
        }
        val supportedModes = display.supportedModes?.map { DisplayModeCandidate(it) }.orEmpty()
        val currentMode = DisplayModeCandidate(display.mode)
        val target = findBestDisplayMode(supportedModes, currentMode, frameRate)
        lease.reconcile(window.attributes.preferredDisplayModeId, target?.modeId, currentMode.modeId) {
            writePreference(window, it)
        }
    }

    /**
     * The actual attached display's current mode and supported rates, not
     * the requested preferredDisplayModeId or the default display.
     */
    fun describeDisplay(): String? {
        val display = attachedWindow?.get()?.decorView?.display ?: return null
        val supported = display.supportedModes?.map { it.refreshRate }.orEmpty().distinct().sorted()
        return "${display.refreshRate}Hz of $supported"
    }

    fun reset() {
        val window = attachedWindow?.get() ?: return
        lease.restore(window.attributes.preferredDisplayModeId) { writePreference(window, it) }
    }

    private fun writePreference(window: Window, modeId: Int) {
        val attrs = window.attributes
        Timber.i("Player display preference ${attrs.preferredDisplayModeId} -> $modeId")
        attrs.preferredDisplayModeId = modeId
        window.attributes = attrs
    }

    companion object {
        fun findBestDisplayMode(
            modes: List<DisplayModeCandidate>,
            currentMode: DisplayModeCandidate,
            targetFrameRate: Float,
        ): DisplayModeCandidate? {
            if (!targetFrameRate.isFinite() || targetFrameRate <= 0f || modes.isEmpty()) return null
            if (currentMode.physicalWidth <= 0 || currentMode.physicalHeight <= 0) return null

            // Frame-rate matching must never select a different resolution.
            // A separate explicit resolution policy owns that decision.
            val candidates = modes.filter {
                it.modeId > 0 && it.refreshRate.isFinite() && it.refreshRate > 0f &&
                    it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }

            val matchingModes = candidates.mapNotNull { candidate ->
                val ratio = candidate.refreshRate / targetFrameRate
                if (!ratio.isFinite() || ratio >= Int.MAX_VALUE.toFloat()) return@mapNotNull null
                val roundedRatio = Math.round(ratio)
                if (roundedRatio < 1) return@mapNotNull null

                val idealRate = targetFrameRate * roundedRatio
                val diff = Math.abs(candidate.refreshRate - idealRate)
                val normalizedDiff = diff / roundedRatio

                // Only consider rates within 0.08 normalized difference
                if (normalizedDiff < 0.08f) {
                    val isExact = normalizedDiff < 0.005f
                    val isCurrent = candidate.modeId == currentMode.modeId
                    MatchedMode(
                        candidate = candidate,
                        isExact = isExact,
                        normalizedDiff = normalizedDiff,
                        roundedRatio = roundedRatio,
                        isCurrent = isCurrent,
                    )
                } else null
            }

            return matchingModes
                .sortedWith(
                    compareBy<MatchedMode> { !it.isExact }
                        .thenBy { it.normalizedDiff }
                        .thenBy { it.roundedRatio }
                        .thenBy { !it.isCurrent }
                        .thenBy { it.candidate.modeId },
                )
                .firstOrNull()
                ?.candidate
        }

        private data class MatchedMode(
            val candidate: DisplayModeCandidate,
            val isExact: Boolean,
            val normalizedDiff: Float,
            val roundedRatio: Int,
            val isCurrent: Boolean,
        )
    }
}

/**
 * Own only a preference that we wrote from the unclaimed (0) value.
 * A pre-existing explicit preference is not ours. If another writer changes
 * an owned value, relinquish the lease for this attachment rather than fight
 * that writer. Equal-valued writes by another owner cannot be detected.
 */
internal class DisplayModePreferenceLease {
    private var owned: Int? = null
    private var relinquished = false

    fun reconcile(observed: Int, target: Int?, current: Int, write: (Int) -> Unit) {
        if (relinquished) return
        if (owned != null && observed != owned) {
            owned = null
            relinquished = true
            return
        }
        if (target == null || target <= 0) {
            restore(observed, write)
            return
        }
        if (owned == null && (observed != 0 || target == current)) return
        if (observed == target) return
        write(target)
        owned = target
    }

    fun restore(observed: Int, write: (Int) -> Unit) {
        val previous = owned ?: return
        if (observed == previous) {
            write(0)
        } else {
            relinquished = true
        }
        owned = null
    }
}

/** Unknown or conflicting selected video evidence must not change display mode. */
internal fun unambiguousSelectedFrameRate(rates: List<Float>): Float? =
    rates.firstOrNull()?.takeIf { first ->
        first.isFinite() && first > 0f && rates.all { it == first }
    }
