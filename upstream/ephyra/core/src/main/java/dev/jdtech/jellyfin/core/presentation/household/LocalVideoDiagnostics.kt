package dev.jdtech.jellyfin.core.presentation.household

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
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
import androidx.compose.ui.platform.LocalView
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
    val lumaBitDepth: Int? = null,
    val chromaBitDepth: Int? = null,
)

@OptIn(UnstableApi::class)
internal fun localVideoTrackInfo(format: Format): LocalVideoTrackInfo = LocalVideoTrackInfo(
    mime = format.sampleMimeType,
    codecs = format.codecs,
    width = format.width,
    height = format.height,
    frameRate = format.frameRate.takeIf { it.isFinite() && it > 0f },
    averageBitrate = format.averageBitrate.takeIf { it > 0 },
    transfer = format.colorInfo?.colorTransfer?.takeIf { it != Format.NO_VALUE },
    lumaBitDepth = format.colorInfo?.lumaBitdepth?.takeIf { it > 0 },
    chromaBitDepth = format.colorInfo?.chromaBitdepth?.takeIf { it > 0 },
)

@OptIn(UnstableApi::class)
internal fun localVideoTransferLabel(transfer: Int?): Int = when (transfer) {
    C.COLOR_TRANSFER_ST2084 -> R.string.erk_video_transfer_pq
    C.COLOR_TRANSFER_HLG -> R.string.erk_video_transfer_hlg
    C.COLOR_TRANSFER_SDR -> R.string.erk_video_transfer_sdr
    else -> R.string.erk_audio_unknown
}

@OptIn(UnstableApi::class)
internal fun selectedVideo(tracks: Tracks): LocalVideoTrackInfo? {
    // An adaptive selection may mark multiple representations selected.
    // Tracks alone cannot identify which one the decoder currently consumes.
    var selected: Format? = null
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSelected(i)) continue
            if (selected != null) return null
            selected = group.getTrackFormat(i)
        }
    }
    return selected?.let(::localVideoTrackInfo)
}


internal fun displayModeDescription(width: Int, height: Int, hz: Float): String? =
    if (width > 0 && height > 0 && hz.isFinite() && hz > 0f)
        "$width × $height · $hz Hz" else null

internal fun displayHdrLabels(types: IntArray): List<String> = types.distinct().sorted().map {
    when (it) {
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
        Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
        Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
        Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
        else -> "#$it"
    }
}

private data class LocalDisplayInfo(val mode: String?, val hdr: List<String>?)

private fun localDisplayInfo(display: Display?): LocalDisplayInfo {
    val mode = runCatching {
        if (Build.VERSION.SDK_INT >= 23) display?.mode?.let {
            displayModeDescription(it.physicalWidth, it.physicalHeight, it.refreshRate)
        } else null
    }.getOrNull()
    val hdr = runCatching {
        if (Build.VERSION.SDK_INT >= 24)
            display?.hdrCapabilities?.supportedHdrTypes?.let(::displayHdrLabels) else null
    }.getOrNull()
    return LocalDisplayInfo(mode, hdr)
}

/** Only the display associated with this view; never assume an external sink from its name. */
@Composable
private fun rememberLocalDisplayInfo(): LocalDisplayInfo {
    val view = LocalView.current
    val manager = remember(view) {
        view.context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    }
    var info by remember(view) { mutableStateOf(localDisplayInfo(view.display)) }
    DisposableEffect(view, manager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) { info = localDisplayInfo(view.display) }
            override fun onDisplayRemoved(displayId: Int) { info = localDisplayInfo(view.display) }
            override fun onDisplayChanged(displayId: Int) { info = localDisplayInfo(view.display) }
        }
        val registered = manager != null && runCatching {
            manager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        }.isSuccess
        info = localDisplayInfo(view.display)
        onDispose {
            if (registered) runCatching { manager?.unregisterDisplayListener(listener) }
        }
    }
    return info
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
    val displayInfo = rememberLocalDisplayInfo()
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
                Text(stringResource(R.string.erk_video_luma_depth, track?.lumaBitDepth?.let { "$it bit" } ?: unknown))
                Text(stringResource(R.string.erk_video_chroma_depth, track?.chromaBitDepth?.let { "$it bit" } ?: unknown))
                Text(stringResource(R.string.erk_display_mode, displayInfo.mode ?: unknown))
                val hdr = displayInfo.hdr
                Text(stringResource(R.string.erk_display_hdr, when {
                    hdr == null -> unknown
                    hdr.isEmpty() -> stringResource(R.string.erk_display_hdr_none)
                    else -> hdr.joinToString(", ")
                }))
                Text(stringResource(R.string.erk_video_output_unverified))
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.erk_tracks_done)) }
        },
    )
}
