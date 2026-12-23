package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.catalog.model.ItemTrickplayInfo

/**
 * CE (#849): how many trickplay sheets [info] has: [ItemTrickplayInfo.thumbnailCount] thumbnails,
 * [ItemTrickplayInfo.tileWidth] x [ItemTrickplayInfo.tileHeight] to a sheet, the last one partly
 * filled. The same count as the player's `TrickplayTiles.sheetCount`.
 */
fun trickplaySheetCount(info: ItemTrickplayInfo): Int {
    if (info.thumbnailCount <= 0) return 0
    val tilesPerSheet = (info.tileWidth * info.tileHeight).coerceAtLeast(1)
    return (info.thumbnailCount - 1) / tilesPerSheet + 1
}
