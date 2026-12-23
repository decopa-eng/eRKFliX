package dev.jdtech.jellyfin.player.cast.presentation

import android.os.SystemClock
import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import dev.jdtech.jellyfin.domain.catalog.model.Playable
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.player.cast.CastPlayerController
import dev.jdtech.jellyfin.player.cast.CastSessionManager
import dev.jdtech.jellyfin.player.cast.models.CastConnectionState
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import dev.jdtech.jellyfin.player.core.domain.models.TrickplayInfo
import dev.jdtech.jellyfin.player.local.domain.TrickplayLoader
import dev.jdtech.jellyfin.player.local.domain.TrickplaySheetFailures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/** The active receiver drag and its preview work, owned by [CastViewModel]. */
internal class CastScrubbing(
    private val scope: CoroutineScope,
    private val sessionManager: CastSessionManager,
    private val playerController: CastPlayerController,
    private val media: PlaybackMedia,
    private val catalog: ItemCatalog,
    private val playerSettings: PlayerSettings,
    private val state: MutableStateFlow<CastUiState>,
) {
    private class CastTrickplay(val info: TrickplayInfo, val loader: TrickplayLoader) {
        fun tileIndex(positionMs: Long): Long =
            (positionMs / info.interval).coerceAtMost(info.thumbnailCount - 1L)
    }

    private var trickplayLoad: Deferred<CastTrickplay?>? = null
    private var trickplayRetryAtMs: Long? = null
    private var activeTrickplay: CastTrickplay? = null
    private var previewJob: Job? = null
    private var previewTile: Long? = null
    private var displayedTile: Long? = null

    private fun currentSeekTarget(): CastSeekTarget? {
        if (sessionManager.connectionState.value != CastConnectionState.CONNECTED) return null
        if (state.value.playbackFailed) return null
        val item = playerController.currentItem.value ?: return null
        val player = playerController.playerState.value
        if (player.duration <= 0L || player.positionItemId != item.item.itemId) return null
        return CastSeekTarget(
            itemId = item.item.itemId,
            sourceId = item.source?.id,
            load = player.load,
            deviceId = sessionManager.connectedDevice.value?.id,
        )
    }

    fun updateSeekTarget() {
        val target = currentSeekTarget()
        val ui = state.value
        if (target == ui.seekTarget) {
            val duration = playerController.playerState.value.duration
            if (target != null && ui.scrubPositionMs?.let { it > duration } == true) {
                if (displayedTile != activeTrickplay?.tileIndex(duration)) {
                    displayedTile = null
                    state.update { it.copy(scrubPreview = null) }
                }
                scrubTo(target, duration)
            }
            return
        }
        release()
        state.update { it.copy(seekTarget = target, scrubPositionMs = null, scrubPreview = null) }
    }

    fun release() {
        cancelPreview()
        trickplayLoad?.cancel()
        trickplayLoad = null
        trickplayRetryAtMs = null
        activeTrickplay?.loader?.release()
        activeTrickplay = null
    }

    private fun cancelPreview() {
        previewJob?.cancel()
        previewJob = null
        previewTile = null
        displayedTile = null
    }

    fun scrubTo(target: CastSeekTarget, positionMs: Long) {
        if (target != state.value.seekTarget || target != currentSeekTarget()) return
        val position = positionMs.coerceIn(0L, playerController.playerState.value.duration)
        state.update { it.copy(scrubPositionMs = position) }
        val source = target.sourceId ?: return
        if (!playerSettings.trickplay) return
        if (trickplayRetryAtMs?.let { SystemClock.elapsedRealtime() < it } == true) return
        val activeTile = activeTrickplay?.tileIndex(position)
        if (activeTile != null && activeTile == previewTile) return
        if (activeTile != null && activeTile == displayedTile) {
            previewJob?.cancel()
            previewTile = activeTile
            return
        }

        val item = playerController.currentItem.value?.item ?: return
        val data =
            trickplayLoad
                ?: scope
                    .async(start = CoroutineStart.LAZY) { loadTrickplay(item, source) }
                    .also { trickplayLoad = it }
        // Keep the sheet download alive as the thumb moves, but only display the latest tile.
        previewJob?.cancel()
        previewJob = scope.launch {
            val preview = data.await() ?: return@launch
            val tile = preview.tileIndex(position)
            previewTile = tile
            val bitmap = preview.loader.tileAt(position)
            ensureActive()
            val activePosition = state.value.scrubPositionMs
            val duration = playerController.playerState.value.duration
            if (
                target != currentSeekTarget() ||
                    activePosition == null ||
                    preview.tileIndex(activePosition.coerceAtMost(duration)) != tile
            ) {
                previewTile = null
                return@launch
            }
            displayedTile = tile.takeIf { bitmap != null }
            if (bitmap == null) previewTile = null
            state.update { it.copy(scrubPreview = bitmap) }
        }
    }

    private suspend fun loadTrickplay(item: PlayerItem, source: MediaSourceId): CastTrickplay? {
        val info =
            try {
                if (item.mediaSourceId == source) {
                    item.trickplayInfo
                } else {
                    (catalog.getItem(item.itemId) as? Playable)?.trickplayInfo?.get(source)?.let {
                        TrickplayInfo(
                            it.width,
                            it.height,
                            it.tileWidth,
                            it.tileHeight,
                            it.thumbnailCount,
                            it.interval,
                            it.bandwidth,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Timber.w(e, "Could not read the Cast source's trickplay layout")
                // Cache a successful lookup without a layout, but retry a transient failure.
                trickplayRetryAtMs =
                    SystemClock.elapsedRealtime() + TrickplaySheetFailures.RETRY_AFTER_MS
                trickplayLoad = null
                return null
            } ?: return null
        if (
            info.interval <= 0 ||
                info.thumbnailCount <= 0 ||
                info.width <= 0 ||
                info.height <= 0 ||
                info.tileWidth <= 0 ||
                info.tileHeight <= 0
        )
            return null
        currentCoroutineContext().ensureActive()
        val loader =
            TrickplayLoader(
                media,
                item.itemId,
                source,
                info.width,
                info.height,
                info.tileWidth,
                info.tileHeight,
                info.thumbnailCount,
                info.interval,
            )
        return CastTrickplay(info, loader).also { activeTrickplay = it }
    }

    fun finishScrub(target: CastSeekTarget, seekTo: (Long) -> Unit) {
        val ui = state.value
        if (target != ui.seekTarget) return
        val position = ui.scrubPositionMs ?: return
        cancelScrub(target)
        if (target == currentSeekTarget()) {
            seekTo(position.coerceAtMost(playerController.playerState.value.duration))
        }
    }

    fun cancelScrub(target: CastSeekTarget) {
        if (target != state.value.seekTarget) return
        cancelPreview()
        state.update { it.copy(scrubPositionMs = null, scrubPreview = null) }
    }
}
