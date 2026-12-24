package dev.jdtech.jellyfin.core.presentation.household

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import dev.jdtech.jellyfin.player.core.domain.models.LocalSubtitleProposal
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

typealias AnalyzeLocalSubtitle = suspend (Uri,ExternalSubtitle,Tracks,Long,Long) -> LocalSubtitleProposal?

/** No timing change until explicit preview. Undo is session-local and never writes a file. */
@Composable
internal fun LocalAutoSubtitleControl(player: Player,uri: Uri,subtitle: ExternalSubtitle,
    delayMs: Long,analyze: AnalyzeLocalSubtitle,canAccess: suspend () -> Boolean,onChange: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    val currentDelay by rememberUpdatedState(delayMs)
    val change by rememberUpdatedState(onChange)
    var open by remember(player,subtitle) { mutableStateOf(false) }
    var busy by remember(player,subtitle) { mutableStateOf(false) }
    var failed by remember(player,subtitle) { mutableStateOf(false) }
    var job by remember(player,subtitle) { mutableStateOf<Job?>(null) }
    var proposal by remember(player,subtitle) { mutableStateOf<LocalSubtitleProposal?>(null) }
    var captured by remember(player,subtitle) { mutableStateOf<Tracks?>(null) }
    var preview by remember(player,subtitle) { mutableStateOf<Pair<Long,Long>?>(null) }
    var generation by remember(player,subtitle) { mutableStateOf(0L) }

    // Media3 1.11.1 DefaultMediaSourceFactory assigns original media source 0,
    // and external configurations source i+1. MergingMediaPeriod prefixes Format.id.
    // Require the original URI and first configuration in addition to selected ID.
    fun matchesOriginalSidecar(): Boolean {
        val configuration=player.currentMediaItem?.localConfiguration ?: return false
        if(configuration.uri!=uri) return false
        val entries=configuration.subtitleConfigurations
        val first=entries.firstOrNull() ?: return false
        return first.id=="erkvision-local-sidecar" && first.uri==subtitle.uri &&
            first.mimeType==subtitle.mimeType && entries.count{it.id=="erkvision-local-sidecar"}==1
    }
    fun undo() {
        val prior = preview
        if (prior != null && currentDelay == prior.second) change(prior.first)
        preview = null
    }
    fun invalidate() {
        generation++
        job?.cancel()
        job = null
        busy = false
        failed = false
        proposal = null
        captured = null
        undo()
    }
    DisposableEffect(player,subtitle) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (captured != null && captured != tracks) invalidate()
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?,reason: Int) { invalidate() }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean,reason: Int) {
                if (playWhenReady && busy) invalidate()
            }
        }
        player.addListener(listener)
        onDispose { job?.cancel(); player.removeListener(listener) }
    }
    TextButton(onClick={open=true}) { Text(stringResource(R.string.erk_auto_sync_open)) }
    if (!open) return
    val candidate = proposal
    AlertDialog(onDismissRequest={if(!busy) open=false},title={Text(stringResource(R.string.erk_auto_sync_open))},
        text={
            Column {
                Text(stringResource(R.string.erk_auto_sync_scope))
                if(busy) Text(stringResource(R.string.erk_auto_sync_busy))
                if(failed) Text(stringResource(R.string.erk_auto_sync_failed))
                if(candidate != null) {
                    Text(stringResource(R.string.erk_auto_sync_value,candidate.delayMs))
                    TextButton(enabled=!busy && preview==null,onClick={
                        val token = generation
                        busy=true
                        job=scope.launch {
                            try {
                                if (canAccess() && matchesOriginalSidecar() && token==generation && player.currentTracks==captured && proposal==candidate) {
                                    preview=currentDelay to candidate.delayMs
                                    change(candidate.delayMs)
                                } else if (token==generation) failed=true
                            } catch(e: CancellationException) {throw e}
                            catch(_:Exception) {if(token==generation) failed=true}
                            finally {if(token==generation) busy=false}
                        }
                    }) {Text(stringResource(R.string.erk_auto_sync_preview))}
                }
                if(preview!=null) TextButton(onClick=::undo) {Text(stringResource(R.string.erk_auto_sync_undo))}
                TextButton(enabled=!busy && preview==null,onClick={
                    invalidate()
                    player.pause()
                    val tracks=player.currentTracks
                    captured=tracks
                    val pos=player.currentPosition
                    val duration=player.duration
                    val token=generation
                    busy=true
                    job=scope.launch {
                        try {
                            val result=if(canAccess() && matchesOriginalSidecar()) analyze(uri,subtitle,tracks,pos,duration) else null
                            if(token==generation) {
                                if(player.currentTracks==tracks && !player.playWhenReady && canAccess() && matchesOriginalSidecar()) proposal=result
                                failed=proposal==null
                            }
                        } catch(e: CancellationException) {throw e}
                        catch(_:Exception) {if(token==generation) failed=true}
                        finally {if(token==generation) busy=false}
                    }
                }) {Text(stringResource(R.string.erk_auto_sync_analyze))}
                if(busy) TextButton(onClick=::invalidate) {Text(stringResource(R.string.erk_auto_sync_cancel))}
            }
        },
        confirmButton={TextButton(enabled=!busy,onClick={open=false}) {Text(stringResource(R.string.erk_tracks_done))}},
    )
}
