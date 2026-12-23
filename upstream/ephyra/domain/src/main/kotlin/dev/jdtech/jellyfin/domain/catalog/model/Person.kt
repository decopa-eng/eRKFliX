package dev.jdtech.jellyfin.domain.catalog.model

import dev.jdtech.jellyfin.domain.common.model.ItemId

data class Person(val id: ItemId, val name: String, val overview: String, val images: ItemImages)
