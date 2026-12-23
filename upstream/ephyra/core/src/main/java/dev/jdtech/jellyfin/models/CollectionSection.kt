package dev.jdtech.jellyfin.models

import dev.jdtech.jellyfin.domain.catalog.model.Item

data class CollectionSection(val id: Int, val name: UiText, val items: List<Item>)
