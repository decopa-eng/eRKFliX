package dev.jdtech.jellyfin.domain.catalog.model

import dev.jdtech.jellyfin.domain.common.model.ItemId

/** CE (#775): a date of a stored item, in epoch milliseconds, from the local database. */
data class StoredItemDate(val itemId: ItemId, val date: Long?)
