package dev.jdtech.jellyfin.player.local.engine

import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Window
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import dev.jdtech.jellyfin.player.local.domain.DisplayRefreshRateManager
import dev.jdtech.jellyfin.player.local.domain.LocalDisplayLifetime
import dev.jdtech.jellyfin.player.local.domain.LocalDisplayEvidence
import dev.jdtech.jellyfin.player.local.domain.LocalSelectedVideo
import dev.jdtech.jellyfin.player.local.domain.LocalVideoGeometry
import dev.jdtech.jellyfin.player.local.domain.localDisplayEvidence
import dev.jdtech.jellyfin.player.local.domain.displayPlaybackEligible
import timber.log.Timber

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
        val evidence = readDisplayEvidence(player)
        if (evidence == null) manager.reset()
        else manager.reconcileVideo(evidence.frameRate, evidence.resolution)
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
    // Display changes can occur without a player event. Reconcile on the
    // main thread, but only while the foreground lifetime owns a lease.
    val displays = window.context.getSystemService(DisplayManager::class.java)
    val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = lifetime.changed()
        override fun onDisplayRemoved(displayId: Int) = lifetime.changed()
        override fun onDisplayChanged(displayId: Int) = lifetime.changed()
    }
    var closed = false
    var observingDisplays = false
    lateinit var observer: LifecycleEventObserver
    fun close() {
        if (closed) return
        closed = true
        lifetime.close()
        if (observingDisplays) safe { displays?.unregisterDisplayListener(displayListener) }
        safe { lifecycle.removeObserver(observer) }
        safe { player.removeListener(listener) }
    }
    observer = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> lifetime.foreground(true)
            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> lifetime.foreground(false)
            Lifecycle.Event.ON_DESTROY -> close()
            else -> Unit
        }
    }
    try {
        player.addListener(listener)
        if (displays != null) {
            safe {
                displays.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
                observingDisplays = true
            }
        }
        lifecycle.addObserver(observer)
        lifetime.foreground(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    } catch (e: Exception) {
        close()
        throw e
    }
    return AutoCloseable { close() }
}

/** Shared Media3 boundary: reject stale playback and map only selected track geometry. */
@OptIn(UnstableApi::class)
internal fun readDisplayEvidence(player: Player, tracks: Tracks = player.currentTracks): LocalDisplayEvidence? {
    if (!displayPlaybackEligible(
            hasMedia = player.currentMediaItem != null,
            idleOrEnded = player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED,
            videoDisabled = C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes,
            hasError = player.playerError != null,
        )) return null
    val selected = buildList {
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        val format = group.getTrackFormat(i)
                        add(LocalSelectedVideo(
                            LocalVideoGeometry(format.width, format.height, format.pixelWidthHeightRatio),
                            format.frameRate,
                        ))
                    }
                }
            }
        }
    }
    val size = player.videoSize
    return localDisplayEvidence(selected, LocalVideoGeometry(size.width, size.height, size.pixelWidthHeightRatio))
}
