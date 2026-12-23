package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.log.port.AppLog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.testing.FakeNetworkConnectivity
import dev.jdtech.jellyfin.testing.FakePlayerSettings
import dev.jdtech.jellyfin.testing.FakeRoles

/** A [PlayQueue] over [repository], a fake of [ItemCatalog] and [PlaybackMedia]. */
internal fun playQueue(repository: FakeRoles, log: AppLog = AppLog.NONE) =
    playQueue(repository.role<ItemCatalog>(), repository.role<PlaybackMedia>(), log)

/** A [PlayQueue] over [catalog], that asks [media] for the sources of its first item. */
internal fun playQueue(catalog: ItemCatalog, media: PlaybackMedia, log: AppLog = AppLog.NONE) =
    PlayQueue(
        catalog,
        ResolvePlayback(media, FakePlayerSettings(), FakeNetworkConnectivity(), true),
        log,
    )

// The queue's operations with the items themselves as what is handed out, as a player that makes
// nothing of them would get them.

internal suspend fun PlayQueue.startWith(
    itemId: ItemId,
    itemKind: ItemKind,
    mediaSourceId: MediaSourceId? = null,
    startFromBeginning: Boolean = false,
    shuffle: Boolean = false,
): QueueStart? = start(itemId, itemKind, mediaSourceId, startFromBeginning, shuffle) { it }

internal suspend fun PlayQueue.nextItem(itemId: ItemId? = null): Item? = next(itemId) { it }

internal suspend fun PlayQueue.previousItem(itemId: ItemId? = null): Item? = previous(itemId) { it }

internal suspend fun PlayQueue.jumpToItem(itemId: ItemId): Item? = jumpTo(itemId) { it }
