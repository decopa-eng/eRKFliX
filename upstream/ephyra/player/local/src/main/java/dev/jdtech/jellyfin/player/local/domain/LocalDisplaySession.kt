package dev.jdtech.jellyfin.player.local.domain

import android.content.res.Configuration
import android.os.Looper
import android.view.Window
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import timber.log.Timber

internal data class LocalDisplayEvidence(val frameRate: Float?, val resolution: DisplayResolution?)

@OptIn(UnstableApi::class)
internal fun localDisplayEvidence(selected: List<Format>, size: VideoSize): LocalDisplayEvidence {
    val rate = unambiguousSelectedFrameRate(selected.map { it.frameRate })
    val resolution = exactDisplayResolution(size.width, size.height, size.pixelWidthHeightRatio)
        ?.takeIf { dimensions -> selected.isNotEmpty() && selected.all {
            it.width == dimensions.width && it.height == dimensions.height && it.pixelWidthHeightRatio == 1f
        } }
    return LocalDisplayEvidence(rate,resolution)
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

/**
 * Only TV's composition calls this adapter. All callbacks run on the main
 * looper. This is a preferred-mode request, never proof of actual HDMI mode.
 */
@OptIn(UnstableApi::class)
internal fun bindLocalDisplaySession(
    player: Player,
    window: Window,
    lifecycle: Lifecycle,
    settings: PlayerSettings,
): AutoCloseable {
    check(Looper.myLooper() == Looper.getMainLooper() && player.applicationLooper == Looper.getMainLooper())
    if (window.context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK !=
        Configuration.UI_MODE_TYPE_TELEVISION || lifecycle.currentState == Lifecycle.State.DESTROYED) {
        return AutoCloseable {}
    }
    val manager = DisplayRefreshRateManager(settings)
    fun reconcile() {
        if (player.playerError != null || player.currentMediaItem == null ||
            player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED ||
            C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes) {
            manager.reset()
            return
        }
        val selected = buildList {
            for (group in player.currentTracks.groups) {
                if (group.type == C.TRACK_TYPE_VIDEO) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) add(group.getTrackFormat(i))
                    }
                }
            }
        }
        val evidence = localDisplayEvidence(selected,player.videoSize)
        manager.reconcileVideo(evidence.frameRate,evidence.resolution)
    }
    // A device-specific preference failure must not abort otherwise playable media.
    fun safe(action: () -> Unit) {
        try { action() } catch (_: Exception) { Timber.w("Local TV display preference unavailable") }
    }
    val lifetime = LocalDisplayLifetime(
        attach = { safe { manager.attachWindow(window) } },
        detach = { safe { manager.detachWindow(window) } },
        update = { safe { reconcile() } },
    )
    val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_VIDEO_SIZE_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAYER_ERROR,
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TRACK_SELECTION_PARAMETERS_CHANGED)) {
                lifetime.changed()
            }
        }
    }
    val observer = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> lifetime.foreground(true)
            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> lifetime.foreground(false)
            Lifecycle.Event.ON_DESTROY -> lifetime.close()
            else -> Unit
        }
    }
    var closed = false
    fun close() {
        if (closed) return
        closed = true
        lifetime.close()
        lifecycle.removeObserver(observer)
        player.removeListener(listener)
    }
    try {
        player.addListener(listener)
        lifecycle.addObserver(observer)
        lifetime.foreground(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    } catch (e: Exception) {
        close()
        throw e
    }
    return AutoCloseable { close() }
}
