package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.core.R

internal data class LocalVideoTrackInfo(
    val mime: String?,
    val codecs: String?,
    val width: Int,
    val height: Int,
    val frameRate: Float?,
    val averageBitrate: Int?,
    val transfer: Int?,
)

@OptIn(UnstableApi::class)
internal fun localVideoTrackInfo(format: Format): LocalVideoTrackInfo = LocalVideoTrackInfo(
    mime = format.sampleMimeType,
    codecs = format.codecs,
    width = format.width,
    height = format.height,
    frameRate = format.frameRate.takeIf { it.isFinite() && it > 0f },
    averageBitrate = format.averageBitrate.takeIf { it > 0 },
    transfer = format.colorInfo?.colorTransfer,
)

@OptIn(UnstableApi::class)
internal fun localVideoTransferLabel(transfer: Int?): Int = when (transfer) {
    C.COLOR_TRANSFER_ST2084 -> R.string.erk_video_transfer_pq
    C.COLOR_TRANSFER_HLG -> R.string.erk_video_transfer_hlg
    C.COLOR_TRANSFER_SDR -> R.string.erk_video_transfer_sdr
    else -> R.string.erk_audio_unknown
}

@OptIn(UnstableApi::class)
private fun selectedVideo(tracks: Tracks): LocalVideoTrackInfo? {
    val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: return null
    return localVideoTrackInfo(group.getTrackFormat(index))
}

/** Track metadata and player-reported size are not a measurement of the physical display. */
@OptIn(UnstableApi::class)
@Composable
internal fun LocalVideoDiagnostics(player: Player) {
    var open by remember(player) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(stringResource(R.string.erk_video_show)) }
    if (!open) return

    var selected by remember(player) { mutableStateOf(selectedVideo(player.currentTracks)) }
    var size by remember(player) { mutableStateOf(player.videoSize) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) { selected = selectedVideo(tracks) }
            override fun onVideoSizeChanged(videoSize: VideoSize) { size = videoSize }
        }
        player.addListener(listener)
        selected = selectedVideo(player.currentTracks)
        size = player.videoSize
        onDispose { player.removeListener(listener) }
    }
    val unknown = stringResource(R.string.erk_audio_unknown)
    val track = selected
    val sourceSize = if (track != null && track.width > 0 && track.height > 0)
        "${track.width} × ${track.height}" else unknown
    val reportedSize = if (size.width > 0 && size.height > 0)
        "${size.width} × ${size.height}" else unknown
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.erk_video_show)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.erk_video_mime, track?.mime ?: unknown))
                Text(stringResource(R.string.erk_video_codec, track?.codecs ?: unknown))
                Text(stringResource(R.string.erk_video_source_size, sourceSize))
                Text(stringResource(R.string.erk_video_reported_size, reportedSize))
                Text(stringResource(R.string.erk_video_fps, track?.frameRate?.let { "$it fps" } ?: unknown))
                Text(stringResource(R.string.erk_video_bitrate, track?.averageBitrate?.let { "$it bit/s" } ?: unknown))
                Text(stringResource(R.string.erk_video_transfer, stringResource(localVideoTransferLabel(track?.transfer))))
                Text(stringResource(R.string.erk_video_output_unverified))
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.erk_tracks_done)) }
        },
    )
}
