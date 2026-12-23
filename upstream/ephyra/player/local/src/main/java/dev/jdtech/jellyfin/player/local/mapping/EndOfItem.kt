package dev.jdtech.jellyfin.player.local.mapping

import androidx.media3.common.Player
import dev.jdtech.jellyfin.player.local.domain.isNewEndOfItem

/**
 * Reads media3's reason and state of an onPlayWhenReadyChanged report for the rule
 * of #477, [isNewEndOfItem] in `domain`, which takes our own values (R27).
 */
fun isNewEndOfItemReport(
    wasPlayWhenReady: Boolean,
    playWhenReady: Boolean,
    reason: Int,
    state: Int,
): Boolean =
    isNewEndOfItem(
        wasPlayWhenReady = wasPlayWhenReady,
        playWhenReady = playWhenReady,
        endOfMediaItem = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
        ready = state == Player.STATE_READY,
    )
