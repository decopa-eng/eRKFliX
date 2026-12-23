package dev.jdtech.jellyfin.application.catalog.port

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemFilter
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemsPage
import dev.jdtech.jellyfin.domain.catalog.model.Library
import dev.jdtech.jellyfin.domain.catalog.model.SortBy
import dev.jdtech.jellyfin.domain.catalog.model.SortOrder
import dev.jdtech.jellyfin.domain.common.model.ItemId

/**
 * #967: the lists a screen shows: libraries, the items of a library, favourites, search, the rows
 * of Home and the downloads. One of the roles the repository was split into (one item by its id is
 * [ItemCatalog]).
 */
interface ItemLists {
    /** CE (#779): with where the list came from: Room answers it while the server is away. */
    suspend fun getLibraries(): ItemsResult<Library>

    /** The libraries the current user sees, in the server's order, of the supported types only. */
    suspend fun getUserViews(): List<Library>

    /**
     * CE (#1054): the libraries Home has a Latest row for: [getUserViews], or the stored libraries
     * (`StoredLibraries`, those that hold a download) while the server is away. Only Home asks
     * this: the editor of Home's rows keeps to the server's libraries, which are what it stores.
     */
    suspend fun getHomeLibraries(): ItemsResult<Library>

    suspend fun getItems(
        parentId: ItemId? = null,
        includeTypes: List<ItemKind>? = null,
        recursive: Boolean = false,
        sortBy: SortBy = SortBy.defaultValue,
        sortOrder: SortOrder = SortOrder.ASCENDING,
        filters: Set<ItemFilter> = emptySet(),
        startIndex: Int? = null,
        limit: Int? = null,
    ): List<Item>

    /**
     * CE: like [getItems], but with the number of items that match in total (ignoring [startIndex]
     * and [limit]) when [includeTotal] is set, so a pager gets its length from its first page
     * instead of a separate [getItemCount]. The server counts only when asked, so leave
     * [includeTotal] off for later pages.
     *
     * The plain page read (#968): the library grid's pager in `modes/film` is built over it (and
     * over [getItems] for the grid without placeholders), with [getItemCount] for the letter index.
     * `application` knows no paging library.
     */
    suspend fun getItemsPage(
        parentId: ItemId? = null,
        includeTypes: List<ItemKind>? = null,
        recursive: Boolean = false,
        sortBy: SortBy = SortBy.defaultValue,
        sortOrder: SortOrder = SortOrder.ASCENDING,
        filters: Set<ItemFilter> = emptySet(),
        startIndex: Int? = null,
        limit: Int? = null,
        includeTotal: Boolean = false,
    ): ItemsPage

    /**
     * CE: the number of items that [getItems] would return, without fetching them. With
     * [nameLessThan], only those whose sort name comes before it.
     */
    suspend fun getItemCount(
        parentId: ItemId? = null,
        includeTypes: List<ItemKind>? = null,
        recursive: Boolean = false,
        filters: Set<ItemFilter> = emptySet(),
        nameLessThan: String? = null,
    ): Int

    /**
     * CE (#140): up to [limit] items of [includeTypes] from all libraries, in random order, that
     * have a backdrop. Online the server picks them; the default (offline) shuffles local items.
     */
    suspend fun getRandomItemsWithBackdrop(includeTypes: List<ItemKind>, limit: Int): List<Item> =
        getItems(includeTypes = includeTypes, recursive = true)
            .filter { it.images.backdrop != null }
            .shuffled()
            .take(limit)

    /** CE (#779): with where the list came from: Room answers it while the server is away. */
    suspend fun getFavoriteItems(): ItemsResult<Item>

    /**
     * Searches movies and shows. With [itemKinds], it searches those kinds instead, with a separate
     * limit per kind so one kind (episodes) can't push the others out (CE, TV search). CE (#779):
     * with where the list came from, as [getFavoriteItems].
     */
    suspend fun getSearchItems(query: String, itemKinds: List<ItemKind>? = null): ItemsResult<Item>

    /**
     * A row of Home. CE (#1054): with where it came from, as [getFavoriteItems]: while the server
     * is away and something of it is downloaded, the store answers Home's rows from the downloads
     * (here a random pick of them). With nothing downloaded the server's error comes through.
     */
    suspend fun getSuggestions(): ItemsResult<Item>

    /** As [getSuggestions]; from the store, the downloads with a resume position. */
    suspend fun getResumeItems(): ItemsResult<Item>

    /**
     * `ItemCatalog.getNextUp` of every series, for Home's row. As [getSuggestions]; from the store,
     * the next downloaded episode of each show.
     */
    suspend fun getNextUpItems(): ItemsResult<Episode>

    /**
     * [includeItemTypes] null leaves the choice to the server. CE (#1054): the Latest row of a
     * stored library (`StoredLibraries`) is its downloads, the newest first, always from the store.
     */
    suspend fun getLatestMedia(
        parentId: ItemId,
        includeItemTypes: List<ItemKind>? = null,
    ): List<Item>

    /** The downloaded items of the current server and user. */
    suspend fun getDownloads(): List<Item>
}
