package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.playback.service.PlaybackEvents
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import kotlin.properties.Delegates

/** Retains each download published by this playlist until the player is released. */
internal fun playlistItems(events: PlaybackEvents) =
    Delegates.observable<List<PlayerItem>>(emptyList()) { _, _, items ->
        events.onQueuedDownloads(items.filter { it.streamCap == null }.map { it.itemId }.toSet())
    }
