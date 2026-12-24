package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

typealias TranslateLocalSubtitle = suspend (ExternalSubtitle,File,(Int,Int)->Unit)->ExternalSubtitle?

/** Explicit EN->TR consent. Add a separate track only after a complete successful result.
 * Leave playback paused after reloading. Original remains available in native track menu.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun LocalTranslationControl(player:Player,source:ExternalSubtitle,root:File,
    translate:TranslateLocalSubtitle,canAccess:suspend()->Boolean) {
    if(source.mimeType!=MimeTypes.APPLICATION_SUBRIP)return
    val scope=rememberCoroutineScope()
    var open by remember(player,source){mutableStateOf(false)}
    var busy by remember(player,source){mutableStateOf(false)}
    var failed by remember(player,source){mutableStateOf(false)}
    var result by remember(player,source){mutableStateOf<ExternalSubtitle?>(null)}
    var added by remember(player,source){mutableStateOf(false)}
    var job by remember(player,source){mutableStateOf<Job?>(null)}
    val done=remember(player,source){AtomicInteger(0)}
    val total=remember(player,source){AtomicInteger(0)}
    var progress by remember(player,source){mutableStateOf(0 to 0)}
    LaunchedEffect(busy) {
        while(busy){progress=done.get() to total.get();delay(250)}
    }
    DisposableEffect(player,source) {
        onDispose {job?.cancel()}
    }
    TextButton(onClick={open=true}){Text(stringResource(R.string.erk_translate_open))}
    if(!open)return
    AlertDialog(onDismissRequest={if(!busy)open=false},
        title={Text(stringResource(R.string.erk_translate_open))},
        text={Column {
            Text(stringResource(R.string.erk_translate_scope))
            if(busy)Text(stringResource(R.string.erk_translate_progress,progress.first,progress.second))
            if(failed)Text(stringResource(R.string.erk_translate_failed))
            if(added)Text(stringResource(R.string.erk_translate_added))
            if(!added && result!=null)TextButton(enabled=!busy,onClick={
                val translated=result ?: return@TextButton
                busy=true
                job=scope.launch {
                    try {
                        if(canAccess()) {
                            val item=requireNotNull(player.currentMediaItem)
                            val original=item.localConfiguration?.subtitleConfigurations.orEmpty()
                            require(original.any{it.id=="erkvision-local-sidecar" && it.uri==source.uri})
                            require(original.none{it.id=="erkvision-translated-tr"})
                            val extra=MediaItem.SubtitleConfiguration.Builder(translated.uri)
                                .setMimeType(translated.mimeType).setId("erkvision-translated-tr")
                                .setLanguage("tr").setLabel("Türkçe (yerel AI)").build()
                            val replacement=item.buildUpon().setSubtitleConfigurations(original+extra).build()
                            val pos=player.currentPosition
                            player.pause()
                            player.setMediaItem(replacement,pos)
                            player.prepare()
                            added=true
                        }else failed=true
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){failed=true}
                    finally{busy=false}
                }
            }){Text(stringResource(R.string.erk_translate_add))}
            if(!added && result==null)TextButton(enabled=!busy,onClick={
                busy=true;failed=false;done.set(0);total.set(0)
                job=scope.launch {
                    try {
                        player.pause()
                        result=if(canAccess())translate(source,root){d,t->done.set(d);total.set(t)}else null
                        failed=result==null
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){failed=true}
                    finally{busy=false}
                }
            }){Text(stringResource(R.string.erk_translate_start))}
            if(busy)TextButton(onClick={job?.cancel()}){Text(stringResource(R.string.erk_translate_cancel))}
        }},
        confirmButton={TextButton(enabled=!busy,onClick={open=false}){Text(stringResource(R.string.erk_tracks_done))}})
}
