package dev.jdtech.jellyfin.domain.catalog.model

import dev.jdtech.jellyfin.domain.common.model.MediaSourceId

interface Playable {
    val sources: List<ItemSource>
    val runtimeTicks: Long
    val trickplayInfo: Map<MediaSourceId, ItemTrickplayInfo>?
}
