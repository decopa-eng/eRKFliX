package dev.jdtech.jellyfin.player.local.presentation

import dev.jdtech.jellyfin.application.playback.service.ReportedStream
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem

/**
 * The player's item as the playback reports see it (step 13 of #970): what [PlayerViewModel] hands
 * the reports service.
 */
fun PlayerItem.toReportedStream(): ReportedStream =
    ReportedStream(
        itemId = itemId,
        mediaSourceId = mediaSourceId,
        playSessionId = playSessionId,
        transcoded = isTranscoded,
        startPositionMs = playbackPosition,
    )
