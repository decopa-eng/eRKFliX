package dev.jdtech.jellyfin.core.presentation.household

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class LocalDocumentSelection(val profileId: String, val uri: Uri)

internal fun localDocumentKey(uriText: String): HouseholdMediaKey {
    val hash = MessageDigest.getInstance("SHA-256").digest(uriText.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return HouseholdMediaKey("local-document", hash)
}

@OptIn(UnstableApi::class)
@Composable
internal fun LocalDocumentPlayback(
    selection: LocalDocumentSelection,
    service: HouseholdProfileService,
    createPlayer: (CoroutineScope) -> Player,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val media = remember(selection.uri) { localDocumentKey(selection.uri.toString()) }
    val playerResult = remember(selection) { runCatching { createPlayer(scope) } }
    val player = playerResult.getOrNull()
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val saveLock = remember { Mutex() }

    suspend fun checkpoint() {
        saveLock.withLock {
            if (player == null || !ready || player.playerError != null) return@withLock
            val ended = player.playbackState == Player.STATE_ENDED
            val position = if (ended) 0L else player.currentPosition.coerceAtLeast(0L)
            try {
                service.recordPlayback(selection.profileId, media, position, ended)
                saveFailed = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                saveFailed = true
            }
        }
    }

    fun close() {
        if (closing) return
        closing = true
        player?.pause()
        scope.launch {
            checkpoint()
            if (saveFailed) closing = false else onClose()
        }
    }

    BackHandler { close() }

    if (player != null) {
        DisposableEffect(player, lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    player.pause()
                    scope.launch { checkpoint() }
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                player.release()
            }
        }
        LaunchedEffect(player, selection) {
            try {
                val previous = service.snapshot().viewing.firstOrNull {
                    it.profileId == selection.profileId && it.media == media
                }
                player.setMediaItem(MediaItem.fromUri(selection.uri), previous?.positionMs ?: 0L)
                player.prepare()
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) player.play()
                while (true) {
                    delay(1_000)
                    if (player.playerError != null) {
                        failed = true
                        break
                    }
                    if (player.playbackState == Player.STATE_READY ||
                        player.playbackState == Player.STATE_ENDED) {
                        ready = true
                        break
                    }
                }
                while (ready && !failed) {
                    delay(10_000)
                    if (player.playerError != null) {
                        failed = true
                        break
                    }
                    checkpoint()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Button(onClick = ::close, enabled = !closing, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.erk_local_close))
        }
        if (player == null || failed) {
            Text(stringResource(R.string.erk_local_error), Modifier.padding(16.dp))
        }
        if (saveFailed) {
            Text(stringResource(R.string.erk_local_save_error), Modifier.padding(16.dp))
            Button(onClick = onClose) { Text(stringResource(R.string.erk_local_exit_without_save)) }
        }
        if (player != null) {
            Text(stringResource(R.string.erk_local_output_unverified), Modifier.padding(8.dp))
            AndroidView(
                factory = { context -> PlayerView(context).apply { this.player = player } },
                modifier = Modifier.fillMaxWidth().weight(1f),
                update = { it.player = player },
                onRelease = { it.player = null },
            )
        }
    }
}
