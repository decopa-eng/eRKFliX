package dev.jdtech.jellyfin.models

import dev.jdtech.jellyfin.domain.catalog.model.CollectionType
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.common.model.ItemId

data class View(val id: ItemId, val name: String, val items: List<Item>, val type: CollectionType)
