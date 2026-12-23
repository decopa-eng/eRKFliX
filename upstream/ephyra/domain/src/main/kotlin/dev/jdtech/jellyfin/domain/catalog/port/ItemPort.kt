package dev.jdtech.jellyfin.domain.catalog.port

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.EpisodeField
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.catalog.model.Person
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.catalog.model.Show
import dev.jdtech.jellyfin.domain.common.model.ItemId
import java.time.LocalDateTime

/**
 * One item of the server and its children (#967): an item by its id as its kind, a show's seasons
 * and episodes, next up, a person and their items. Knows nothing about downloads: an item has only
 * its remote sources. Failures are thrown as `ServerException` (#756).
 */
interface ItemPort {
    suspend fun item(id: ItemId): Item?

    suspend fun movie(id: ItemId): Movie

    suspend fun show(id: ItemId): Show

    suspend fun season(id: ItemId): Season

    suspend fun episode(id: ItemId): Episode

    suspend fun seasons(seriesId: ItemId): List<Season>

    /** [dateCutoff] comes from a preference; the repository computes it. */
    suspend fun nextUp(seriesId: ItemId?, dateCutoff: LocalDateTime?): List<Episode>

    suspend fun episodes(
        seriesId: ItemId,
        seasonId: ItemId?,
        fields: Set<EpisodeField>?,
        startItemId: ItemId?,
        limit: Int?,
    ): List<Episode>

    suspend fun person(id: ItemId): Person

    suspend fun personItems(
        personIds: List<ItemId>,
        kinds: List<ItemKind>?,
        recursive: Boolean,
        limit: Int?,
    ): List<Item>
}
