package dev.jdtech.jellyfin.core.presentation.household

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.core.R

internal data class AdvertisedDigitalOutput(val type: Int, val encodings: List<Int>)

internal fun advertisedEncodingLabel(encoding: Int): String? = when (encoding) {
    AudioFormat.ENCODING_AC3 -> "AC-3"
    AudioFormat.ENCODING_E_AC3 -> "E-AC-3"
    AudioFormat.ENCODING_E_AC3_JOC -> "E-AC-3 JOC"
    AudioFormat.ENCODING_DOLBY_TRUEHD -> "TrueHD"
    AudioFormat.ENCODING_DTS -> "DTS"
    AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
    else -> null
}

internal fun digitalOutputLabel(type: Int): String? = when (type) {
    AudioDeviceInfo.TYPE_HDMI -> "HDMI"
    AudioDeviceInfo.TYPE_HDMI_ARC -> "ARC"
    AudioDeviceInfo.TYPE_HDMI_EARC -> "eARC"
    else -> null
}

private fun advertisedOutputs(manager: AudioManager?): List<AdvertisedDigitalOutput>? =
    runCatching {
        manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.mapNotNull { device ->
            if (digitalOutputLabel(device.type) == null) null
            else AdvertisedDigitalOutput(device.type, device.encodings.toList().distinct().sorted())
        }
    }.getOrNull()

private fun selectedAudioDescription(tracks: Tracks): String? {
    val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: return null
    val format = group.getTrackFormat(index)
    return listOfNotNull(
        format.sampleMimeType,
        format.channelCount.takeIf { it > 0 }?.let { "$it ch" },
        format.sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
    ).joinToString(" · ").ifBlank { null }
}

/** Enumerated output devices and selected track are NOT measurements of the active audio sink. */
@OptIn(UnstableApi::class)
@Composable
internal fun LocalAudioDiagnostics(player: Player) {
    var expanded by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.erk_audio_hide else R.string.erk_audio_show))
        }
        LocalVideoDiagnostics(player)
    }
    if (!expanded) return

    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var outputs by remember(manager) { mutableStateOf(advertisedOutputs(manager)) }
    var selected by remember(player) { mutableStateOf(selectedAudioDescription(player.currentTracks)) }

    DisposableEffect(manager, player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                selected = selectedAudioDescription(tracks)
            }
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                outputs = advertisedOutputs(manager)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                outputs = advertisedOutputs(manager)
            }
        }
        player.addListener(listener)
        val registered = manager != null && runCatching {
            manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }.isSuccess
        if (!registered) outputs = advertisedOutputs(manager)
        onDispose {
            player.removeListener(listener)
            if (registered) runCatching { manager?.unregisterAudioDeviceCallback(callback) }
        }
    }

    Column(Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.erk_audio_selected, selected ?: stringResource(R.string.erk_audio_unknown)))
        val available = outputs
        if (available.isNullOrEmpty()) {
            Text(stringResource(R.string.erk_audio_no_hdmi))
        } else {
            for (output in available) {
                val encodings = output.encodings.mapNotNull(::advertisedEncodingLabel).distinct()
                Text(
                    stringResource(
                        R.string.erk_audio_advertised,
                        digitalOutputLabel(output.type).orEmpty(),
                        encodings.joinToString(", ").ifBlank { stringResource(R.string.erk_audio_unknown) },
                    ),
                )
            }
        }
        Text(stringResource(R.string.erk_audio_not_verified))
    }
}
