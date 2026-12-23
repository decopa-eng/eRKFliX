package dev.jdtech.jellyfin.application.catalog.port

import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemFilter
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Library
import dev.jdtech.jellyfin.domain.catalog.model.SortBy
import dev.jdtech.jellyfin.domain.catalog.model.SortOrder
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.ServerId
import dev.jdtech.jellyfin.domain.common.model.UserId
import dev.jdtech.jellyfin.domain.server.model.AccountKey

/**
 * CE (#775), #966: the lists the store answers while the server is away: downloaded favourites,
 * search results, the stored libraries (`StoredLibraries`) and, CE (#1054), the rows of Home
 * ([homeSuggestions], [resumeItems], [nextUp]). Only the rows of the given server and the user data
 * of the given user (#718), and only what has a finished download: something that can play. The
 * rows are sorted and filtered before they are mapped, so only what a screen shows is made into
 * items ([StoredRows]).
 *
 * Downloads are stored per server (#718): a query that is of one server takes its [ServerId], one
 * of a user on a server an [AccountKey]. One of the roles of the download store;
 * `RoomDownloadStore` in `data` implements them all.
 */
interface StoredItemLists {
    /** The downloaded favourite movies, shows and episodes of [userId], in that order. */
    suspend fun favorites(serverId: ServerId, userId: UserId): StoredRows<Item>

    /**
     * By name, as the server's search: movies and shows unless [kinds] says otherwise, at most
     * [limitPerKind] of each kind.
     */
    suspend fun search(
        serverId: ServerId,
        query: String,
        kinds: List<ItemKind>?,
        limitPerKind: Int,
    ): StoredRows<Item>

    /** Whether anything of the server is downloaded (finished), favourite or not. */
    suspend fun hasDownloads(serverId: ServerId): Boolean

    /**
     * CE (#1054): Home's suggestions while the server is away: at most [limit] of the downloaded
     * movies and shows, picked at random on each read.
     */
    suspend fun homeSuggestions(serverId: ServerId, limit: Int): StoredRows<Item>

    /**
     * CE (#1054): Continue Watching while the server is away: the downloaded movies and episodes
     * [userId] has a resume position in, the one played last first (`WatchRows` in `domain`).
     */
    suspend fun resumeItems(serverId: ServerId, userId: UserId): StoredRows<Item>

    /**
     * CE (#1054): Next Up while the server is away: of each show with downloaded episodes, the
     * downloaded episode after the last one [userId] played, or the first when none is played
     * (`WatchRows` in `domain`). Specials are left out.
     */
    suspend fun nextUp(serverId: ServerId, userId: UserId): StoredRows<Episode>

    /**
     * Each stored library that holds something, named by [names]. CE (#781): with the artwork of
     * the most recently downloaded of its items that has some stored ([storedImage]: whether the
     * file of that image was saved with the download), a backdrop before a poster.
     */
    suspend fun libraries(
        serverId: ServerId,
        names: StoredLibraryNames,
        storedImage: (itemId: ItemId, image: String) -> Boolean,
    ): List<Library>

    /**
     * The rows of stored library [libraryId], sorted as the server would. Filters the store cannot
     * answer are left out rather than failing the grid; so are sorts it has no data for (critic
     * rating), which fall back to the name.
     */
    suspend fun libraryContents(
        serverId: ServerId,
        userId: UserId,
        libraryId: ItemId,
        sortBy: SortBy,
        sortOrder: SortOrder,
        filters: Set<ItemFilter>,
    ): StoredRows<Item>

    /** How many rows of [libraryId] sort before [nameLessThan] (all with null), for the A–Z bar. */
    suspend fun libraryCount(
        serverId: ServerId,
        userId: UserId,
        libraryId: ItemId,
        filters: Set<ItemFilter>,
        nameLessThan: String?,
    ): Int
}
