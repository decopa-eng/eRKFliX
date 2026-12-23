package dev.jdtech.jellyfin.application.catalog.port

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.EpisodeField
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.catalog.model.Person
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.catalog.model.Show
import dev.jdtech.jellyfin.domain.common.model.ItemId

/**
 * #967: one item by its id, the seasons and episodes of a show, and people. One of the roles the
 * repository was split into (the lists are [ItemLists]). A downloaded item is answered from Room
 * when the server is away (CE, #281).
 */
interface ItemCatalog {
    suspend fun getItem(itemId: ItemId): Item?

    suspend fun getMovie(itemId: ItemId): Movie

    suspend fun getShow(itemId: ItemId): Show

    suspend fun getSeason(itemId: ItemId): Season

    suspend fun getEpisode(itemId: ItemId): Episode

    suspend fun getSeasons(seriesId: ItemId, offline: Boolean = false): List<Season>

    /** The episodes of one season, or with a null [seasonId] (CE, #252) of the whole series. */
    suspend fun getEpisodes(
        seriesId: ItemId,
        seasonId: ItemId?,
        fields: Set<EpisodeField>? = null,
        startItemId: ItemId? = null,
        limit: Int? = null,
        offline: Boolean = false,
    ): List<Episode>

    /** The next episodes to watch: of [seriesId], or with null of every series (Home's row). */
    suspend fun getNextUp(seriesId: ItemId? = null): List<Episode>

    suspend fun getPerson(personId: ItemId): Person

    suspend fun getPersonItems(
        personIds: List<ItemId>,
        includeTypes: List<ItemKind>? = null,
        recursive: Boolean = true,
        limit: Int? = null,
    ): List<Item>

    /**
     * The backdrop of [seasonId], whether or not the season has one of its own; the server answers
     * 404 when it has none. Null when no server is set.
     */
    fun seasonBackdropUrl(seasonId: ItemId): String?
}
