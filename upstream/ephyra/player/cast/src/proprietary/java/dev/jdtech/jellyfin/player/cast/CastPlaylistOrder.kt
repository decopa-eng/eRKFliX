package dev.jdtech.jellyfin.player.cast

import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaStatus
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.looksLikeJellyfinId
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * The playlist's order, as far as it is known. A PlaylistManager returns a neighbour once, so the
 * answer is kept: it is asked again each time the receiver moves to another item, and after an
 * audio switch replaced the receiver's queue.
 */
internal class CastPlaylistOrder {
    private val playerItems = HashMap<ItemId, PlayerItem>()
    private val nextOf = HashMap<ItemId, ItemId>()
    private val previousOf = HashMap<ItemId, ItemId>()

    /** [item] is in the playlist; where is not known yet. */
    fun add(item: PlayerItem) {
        playerItems[item.itemId] = item
    }

    /** A new playlist that starts with [item]: what was known of the last one is gone. */
    fun restart(item: PlayerItem) {
        clear()
        add(item)
    }

    /**
     * What the PlaylistManager answered for the items around [itemId]. `null` is no answer, not
     * "there is none": the manager gives each neighbour once, and an earlier answer stays.
     */
    fun setNeighbours(itemId: ItemId, next: PlayerItem?, previous: PlayerItem?) {
        if (next != null) {
            playerItems[next.itemId] = next
            nextOf[itemId] = next.itemId
            previousOf[next.itemId] = itemId
        }
        if (previous != null) {
            playerItems[previous.itemId] = previous
            previousOf[itemId] = previous.itemId
            nextOf[previous.itemId] = itemId
        }
    }

    /** Accept each handoff before the next lookup can suspend or be cancelled (#1141). */
    suspend fun loadNeighbours(
        itemId: ItemId,
        next: suspend () -> PlayerItem?,
        previous: suspend () -> PlayerItem?,
        isCurrentPlaylist: () -> Boolean,
        onNextLoaded: suspend () -> Unit = {},
    ): Boolean {
        val nextItem = next()
        if (!isCurrentPlaylist()) return false
        setNeighbours(itemId, next = nextItem, previous = null)
        onNextLoaded()
        if (!isCurrentPlaylist()) return false
        val previousItem = previous()
        if (!isCurrentPlaylist()) return false
        setNeighbours(itemId, next = null, previous = previousItem)
        return true
    }

    fun next(itemId: ItemId): PlayerItem? = nextOf[itemId]?.let { playerItems[it] }

    fun previous(itemId: ItemId): PlayerItem? = previousOf[itemId]?.let { playerItems[it] }

    fun hasNext(itemId: ItemId): Boolean = next(itemId) != null

    fun hasPrevious(itemId: ItemId): Boolean = previous(itemId) != null

    fun clear() {
        playerItems.clear()
        nextOf.clear()
        previousOf.clear()
    }
}

/** An item in the receiver's queue: the receiver's id for it, and the Jellyfin item it plays. */
internal data class ReceiverQueueItem(
    val queueItemId: Int,
    val itemId: ItemId?,
    val mediaToken: String? = null,
)

/** Where a new item goes in the receiver's queue. */
internal sealed interface QueueInsert {
    /** Nowhere: the item is in the queue already, or the receiver plays something else now. */
    data object Skip : QueueInsert

    data class Before(val queueItemId: Int) : QueueInsert

    data object AtEnd : QueueInsert
}

/**
 * The id the Cast SDK gives a queue item that does not exist (`MediaQueueItem.INVALID_ITEM_ID`).
 */
internal const val NO_QUEUE_ITEM = 0

/**
 * The receiver's queue as its status tells it. Right after a load the status names the queue item
 * the receiver plays and carries its media, while its list of queue items can still be empty: the
 * receiver had not sent it, and does not until the queue changes (#922). The queue is then that one
 * item, [loadedItemId] the item its media is for.
 */
internal fun receiverQueue(
    items: List<ReceiverQueueItem>,
    currentQueueItemId: Int,
    loadedItemId: ItemId?,
): List<ReceiverQueueItem> =
    if (items.isNotEmpty() || loadedItemId == null || currentQueueItemId == NO_QUEUE_ITEM) items
    else listOf(ReceiverQueueItem(currentQueueItemId, loadedItemId))

/**
 * Where [itemId] goes in the receiver's [queue] to sit right [before] or after [current], the item
 * the neighbours were looked up for. [currentQueueItemId] is the queue item the receiver plays. If
 * that is no longer [current], the user started something else or the receiver moved on, and the
 * item would land next to the wrong one.
 */
internal fun queueInsertPosition(
    queue: List<ReceiverQueueItem>,
    currentQueueItemId: Int,
    current: ItemId,
    itemId: ItemId,
    before: Boolean,
): QueueInsert {
    val currentIndex = queue.indexOfFirst { it.queueItemId == currentQueueItemId }
    if (queue.getOrNull(currentIndex)?.itemId != current) return QueueInsert.Skip
    if (queue.any { it.itemId == itemId }) return QueueInsert.Skip
    if (before) return QueueInsert.Before(currentQueueItemId)
    return queue.getOrNull(currentIndex + 1)?.let { QueueInsert.Before(it.queueItemId) }
        ?: QueueInsert.AtEnd
}

/** Maps receiver status to the insertion rule, using stable queue item ids. */
internal fun MediaStatus.queueInsertPosition(current: ItemId, itemId: ItemId, before: Boolean) =
    queueInsertPosition(
        queue =
            receiverQueue(
                items =
                    queueItems.map {
                        ReceiverQueueItem(queueItemId = it.itemId, itemId = it.media?.castItemId())
                    },
                currentQueueItemId = currentItemId,
                loadedItemId = mediaInfo?.castItemId(),
            ),
        currentQueueItemId = currentItemId,
        current = current,
        itemId = itemId,
        before = before,
    )

/** The Jellyfin item [this] media was built for, from the custom data the sender gave it. */
internal fun MediaInfo.castItemId(): ItemId? = customData?.optString("itemId")?.castItemIdOrNull()

/**
 * The item id a receiver's custom data names, or null when it names none: empty, or not an id this
 * app sent (another sender's media on the receiver). Before #773 the `UUID` parse rejected those;
 * an id is opaque text now, so its form is checked instead.
 */
internal fun String.castItemIdOrNull(): ItemId? = takeIf { it.looksLikeJellyfinId() }?.toItemId()

/** Holds one receiver visit; missing initial status is supplied by its first matching update. */
internal class CastQueueVisit(
    private val itemId: ItemId,
    initial: ReceiverQueueItem?,
    private val current: () -> ReceiverQueueItem?,
    private val active: () -> Boolean,
    private val changes: StateFlow<Int>,
    private val bindingAllowed: () -> Boolean = { true },
    private val expectedMediaToken: String? = null,
) {
    private var anchor = bindingItem(initial)

    // Until the anchor arrives, local availability may be published, but insertion must wait.
    fun isCurrent(): Boolean = active() && (anchor == null || matchingItem(current()) == anchor)

    /** Replacement needs a different queue id or a new non-null token on the matching item. */
    fun hasReceiverReplacement(): Boolean {
        val previous = anchor ?: return false
        val now = matchingItem(current()) ?: return false
        return now.queueItemId != previous.queueItemId ||
            (now.mediaToken != null && now.mediaToken != previous.mediaToken)
    }

    suspend fun awaitReceiver(): Boolean {
        changes.first {
            if (!active() || anchor != null) true
            else {
                if (bindingAllowed()) anchor = bindingItem(current())
                anchor != null
            }
        }
        return anchor != null && isCurrent()
    }

    private fun matchingItem(item: ReceiverQueueItem?): ReceiverQueueItem? = item?.takeIf {
        it.itemId == itemId && it.queueItemId != NO_QUEUE_ITEM
    }

    private fun bindingItem(item: ReceiverQueueItem?): ReceiverQueueItem? =
        matchingItem(item)?.takeIf {
            expectedMediaToken == null || it.mediaToken == expectedMediaToken
        }
}

internal fun MediaStatus.receiverQueueItem(): ReceiverQueueItem =
    receiverQueueItem(currentItemId, getQueueItemById(currentItemId)?.media, mediaInfo)

internal fun receiverQueueItem(
    queueItemId: Int,
    queueMedia: MediaInfo?,
    mediaInfo: MediaInfo?,
): ReceiverQueueItem {
    val media = queueMedia?.takeIf { it.castItemId() != null } ?: mediaInfo
    return ReceiverQueueItem(queueItemId, media?.castItemId(), media?.castMediaToken())
}

/**
 * Which Jellyfin item the receiver's status points to (#1027):
 * - [positionItemId]: the item whose position and duration the receiver is reporting, or `null`
 *   while the receiver is transitioning to another queue item.
 * - [receiverItemId]: the item the receiver is moving to or playing, for [CastPlaybackReporter].
 */
internal data class ReceiverItems(val positionItemId: ItemId?, val receiverItemId: ItemId?)

internal fun resolveReceiverItems(
    currentQueueItemId: Int,
    loadingQueueItemId: Int,
    currentItemId: ItemId?,
    loadingItemId: ItemId?,
    mediaInfoItemId: ItemId?,
): ReceiverItems {
    val loadingNext =
        loadingQueueItemId != NO_QUEUE_ITEM && loadingQueueItemId != currentQueueItemId
    if (loadingNext) {
        val nextItemId = loadingItemId ?: mediaInfoItemId?.takeIf { it != currentItemId }
        return ReceiverItems(positionItemId = null, receiverItemId = nextItemId)
    }
    if (mediaInfoItemId != null && mediaInfoItemId != currentItemId) {
        return ReceiverItems(positionItemId = null, receiverItemId = mediaInfoItemId)
    }
    return ReceiverItems(positionItemId = currentItemId, receiverItemId = currentItemId)
}
