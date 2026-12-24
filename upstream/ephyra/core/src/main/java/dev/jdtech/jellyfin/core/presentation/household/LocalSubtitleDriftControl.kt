package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

typealias CorrectLocalSubtitleDrift = suspend (android.net.Uri,ExternalSubtitle,androidx.media3.common.Tracks,Long,File,(Int,Int)->Unit)->ExternalSubtitle?

@OptIn(UnstableApi::class)
@Composable
internal fun LocalSubtitleDriftControl(player:Player,uri:android.net.Uri,source:ExternalSubtitle,root:File,
    correct:CorrectLocalSubtitleDrift,canAccess:suspend()->Boolean) {
    if(source.mimeType!=MimeTypes.APPLICATION_SUBRIP)return
    val scope=rememberCoroutineScope()
    var open by remember(player,source){mutableStateOf(false)}
    var busy by remember(player,source){mutableStateOf(false)}
    var failed by remember(player,source){mutableStateOf(false)}
    var result by remember(player,source){mutableStateOf<ExternalSubtitle?>(null)}
    var previous by remember(player,source){mutableStateOf<MediaItem?>(null)}
    var capturedItem by remember(player,source){mutableStateOf<MediaItem?>(null)}
    var capturedTracks by remember(player,source){mutableStateOf<androidx.media3.common.Tracks?>(null)}
    var added by remember(player,source){mutableStateOf(false)}
    var job by remember(player,source){mutableStateOf<Job?>(null)}
    val done=remember(player,source){AtomicInteger(0)}
    val total=remember(player,source){AtomicInteger(0)}
    var progress by remember(player,source){mutableStateOf(0 to 0)}
    fun originalSidecar():Boolean {
        val cfg=player.currentMediaItem?.localConfiguration?:return false
        val entries=cfg.subtitleConfigurations
        return cfg.uri==uri && entries.firstOrNull()?.let{it.id=="erkvision-local-sidecar"&&it.uri==source.uri&&it.mimeType==source.mimeType}==true
            && entries.none{it.id=="erkvision-drift-corrected"}
    }
    DisposableEffect(player,source){onDispose{job?.cancel()}}
    LaunchedEffect(busy){while(busy){progress=done.get() to total.get();delay(250)}}
    TextButton(onClick={open=true}){Text(stringResource(R.string.erk_drift_open))}
    if(!open)return
    AlertDialog(onDismissRequest={if(!busy)open=false},title={Text(stringResource(R.string.erk_drift_open))},
        text={Column{
            Text(stringResource(R.string.erk_drift_scope))
            if(busy)Text(stringResource(R.string.erk_drift_progress,progress.first,progress.second))
            if(failed)Text(stringResource(R.string.erk_drift_failed))
            if(result!=null&&!added)TextButton(enabled=!busy,onClick={
                val fixed=result?:return@TextButton
                busy=true;job=scope.launch{
                    try{
                        val item=requireNotNull(player.currentMediaItem)
                        val configs=item.localConfiguration?.subtitleConfigurations.orEmpty()
                        require(canAccess()&&originalSidecar()&&!player.playWhenReady)
                        require(player.currentMediaItem==capturedItem&&player.currentTracks==capturedTracks) { "Playback selection changed; re-analyze" }
                        val extra=MediaItem.SubtitleConfiguration.Builder(fixed.uri).setMimeType(fixed.mimeType)
                            .setId("erkvision-drift-corrected").setLabel("Timing corrected (experimental)").build()
                        val pos=player.currentPosition;previous=item;player.pause()
                        player.setMediaItem(item.buildUpon().setSubtitleConfigurations(configs+extra).build(),pos)
                        player.prepare();added=true
                    }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
                }
            }){Text(stringResource(R.string.erk_drift_add))}
            if(added)TextButton(enabled=!busy,onClick={
                busy=true;job=scope.launch{
                    try{val item=requireNotNull(previous);require(canAccess());val pos=player.currentPosition
                        player.pause();player.setMediaItem(item,pos);player.prepare();added=false;result=null;previous=null;capturedItem=null;capturedTracks=null
                    }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
                }
            }){Text(stringResource(R.string.erk_drift_undo))}
            if(result==null&&!busy&&!added)TextButton(onClick={
                failed=false;busy=true;done.set(0);total.set(0);job=scope.launch{
                    try{player.pause();val item=requireNotNull(player.currentMediaItem);val tracks=player.currentTracks;val duration=player.duration
                        require(duration>0&&originalSidecar()&&canAccess())
                        capturedItem=item;capturedTracks=tracks
                        result=correct(uri,source,tracks,duration,root){d,t->done.set(d);total.set(t)}
                        if(player.currentMediaItem!=capturedItem || player.currentTracks!=capturedTracks) result=null
                        failed=result==null
                    }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
                }
            }){Text(stringResource(R.string.erk_drift_analyze))}
            if(busy)TextButton(onClick={job?.cancel()}){Text(stringResource(R.string.erk_drift_cancel))}
        }},confirmButton={TextButton(enabled=!busy,onClick={open=false}){Text(stringResource(R.string.erk_tracks_done))}})
}
