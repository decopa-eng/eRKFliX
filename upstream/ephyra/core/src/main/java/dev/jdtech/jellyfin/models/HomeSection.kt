package dev.jdtech.jellyfin.models

import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.common.model.ItemId

data class HomeSection(val id: ItemId, val name: UiText, val items: List<Item>)
