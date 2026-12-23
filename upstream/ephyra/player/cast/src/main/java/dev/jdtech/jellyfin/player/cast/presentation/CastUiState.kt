package dev.jdtech.jellyfin.player.cast.presentation

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Segment
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.player.cast.models.CastAvailability
import dev.jdtech.jellyfin.player.cast.models.CastConnectionState
import dev.jdtech.jellyfin.player.cast.models.CastPlayerState
import dev.jdtech.jellyfin.player.cast.models.Device
import dev.jdtech.jellyfin.player.core.domain.models.PlayerChapter
import dev.jdtech.jellyfin.player.core.domain.models.Track
import dev.jdtech.jellyfin.player.local.R as PlayerLocalR

/** What the receiver plays, or played last, as the Cast surfaces show it. */
data class CastNowPlaying(
    val itemId: ItemId,
    val kind: ItemKind,
    /** The film's or the episode's own name. */
    val title: String,
    val seriesName: String? = null,
    /** `S03E01`, or `S03E01-E02` for a double episode. */
    val episodeCode: String? = null,
    val artwork: Uri? = null,
)

/** Where the device sheet stands with finding receivers. */
enum class CastDiscovery {
    IDLE,
    SEARCHING,

    /** The search ran its time. With no devices, that is the "nothing found" state. */
    DONE,
}

/** A scrub belongs to this receiver load, even if the same item is loaded again. */
data class CastSeekTarget(
    val itemId: ItemId,
    val sourceId: MediaSourceId?,
    val load: Int,
    val deviceId: String?,
)

data class CastUiState(
    val availability: CastAvailability = CastAvailability.NOT_IN_BUILD,
    val connectionState: CastConnectionState = CastConnectionState.DISCONNECTED,
    val discovery: CastDiscovery = CastDiscovery.IDLE,
    val devices: List<Device> = emptyList(),
    /** The receiver that is connected, connecting or reconnecting. */
    val device: Device? = null,
    /** The receiver the last attempt to connect failed on, until the next attempt. */
    val connectFailedDevice: String? = null,
    val nowPlaying: CastNowPlaying? = null,
    /** What ended when the queue ran out, for "play again". */
    val finished: CastNowPlaying? = null,
    /** The receiver could not play what it was given, until something plays again. */
    val playbackFailed: Boolean = false,
    /** What failed, when the receiver got as far as knowing it. */
    val failedItem: CastNowPlaying? = null,
    val canRetry: Boolean = false,
    /** Something was sent to the receiver and has not started, or failed, yet. */
    val isStarting: Boolean = false,
    /** What is starting, when it is something that was shown before (a retry, "play again"). */
    val startingItem: CastNowPlaying? = null,
    val player: CastPlayerState = CastPlayerState(),
    val chapters: List<PlayerChapter> = emptyList(),
    /** CE (#681): every segment of the item, for the seek bar. */
    val segments: List<Segment> = emptyList(),
    val segment: Segment? = null,
    @param:StringRes val skipSegmentLabel: Int = PlayerLocalR.string.player_controls_skip_intro,
    val audioTracks: List<Track> = emptyList(),
    val subtitleTracks: List<Track> = emptyList(),
    val seekTarget: CastSeekTarget? = null,
    val scrubPositionMs: Long? = null,
    val scrubPreview: Bitmap? = null,
) {
    val isConnected: Boolean
        get() = connectionState == CastConnectionState.CONNECTED

    /** A session that was up lost its receiver and is trying to get it back. */
    val isReconnecting: Boolean
        get() = connectionState == CastConnectionState.CONNECTING && nowPlaying != null
}

sealed interface CastEvent {
    /** The session ended without the user ending it here. */
    data class Disconnected(val deviceName: String) : CastEvent
}
