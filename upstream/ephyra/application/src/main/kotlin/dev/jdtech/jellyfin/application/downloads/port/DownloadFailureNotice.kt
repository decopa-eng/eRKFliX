package dev.jdtech.jellyfin.application.downloads.port

import dev.jdtech.jellyfin.domain.catalog.model.Item

/**
 * Tells the user that the download of an item failed for good (#970, ADR 0003 step 6): the queue
 * calls it for a failure that stays failed (rows 18, 20 and 21 of the table), not for one it
 * retries by itself. `downloads` implements it with a notification, one per item.
 */
fun interface DownloadFailureNotice {
    fun notifyFailed(item: Item)
}
