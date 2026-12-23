package dev.jdtech.jellyfin.application.downloads.port

import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource

/**
 * Deletes a downloaded item's local files and database rows. Implemented by `Downloader` in
 * `downloads`; bound to [None] on TV where downloads do not exist (TV ADR 0007).
 */
interface DownloadDeleter {
    suspend fun deleteItem(item: Item, source: ItemSource)

    object None : DownloadDeleter {
        override suspend fun deleteItem(item: Item, source: ItemSource) = Unit
    }
}
