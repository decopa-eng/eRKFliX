package dev.jdtech.jellyfin.application.downloads.port

import dev.jdtech.jellyfin.domain.catalog.model.ItemTrickplayInfo
import dev.jdtech.jellyfin.domain.catalog.model.Segment
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId
import dev.jdtech.jellyfin.domain.common.model.ServerId
import dev.jdtech.jellyfin.domain.server.model.AccountKey

/**
 * #967: the segments and the trickplay layout a download stores with its item.
 *
 * Downloads are stored per server (#718): a query that is of one server takes its [ServerId], one
 * of a user on a server an [AccountKey]. A row is otherwise keyed as Room keys it. One of the roles
 * the download store was split into (#967); `RoomDownloadStore` in `data` implements them all.
 */
interface DownloadSegmentsAndTrickplay {
    /** #966: the stored segments of [itemId], none when nothing is stored for it. */
    suspend fun segments(itemId: ItemId): List<Segment>

    /** Replaces the stored segments of [itemId] with [segments], in one transaction. */
    suspend fun replaceSegments(itemId: ItemId, segments: List<Segment>)

    suspend fun deleteSegments(itemId: ItemId)

    /** The stored trickplay layout of source [sourceId], or null when none is stored. */
    suspend fun trickplayInfo(sourceId: MediaSourceId): ItemTrickplayInfo?

    /** Stores [info], the trickplay layout of source [sourceId]. */
    suspend fun insertTrickplayInfo(sourceId: MediaSourceId, info: ItemTrickplayInfo)
}
