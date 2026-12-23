package dev.jdtech.jellyfin.application.catalog.service

import dev.jdtech.jellyfin.application.catalog.port.StoredItemLists
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.toItemId

/**
 * CE (#775): the libraries the Media tab shows while the server is away, holding the downloaded
 * movies and shows, and (#1076) the downloaded music videos and home videos. Room does not know
 * which server library a download came from. The server does not know these ids, so whatever asks
 * for their contents gets Room's answer. #966: here, beside [StoredItemLists], which lists them.
 */
object StoredLibraries {
    val MOVIES: ItemId = "a1b2c3d4-0000-0000-0000-000000000001".toItemId()
    val SHOWS: ItemId = "a1b2c3d4-0000-0000-0000-000000000002".toItemId()
    val MUSIC_VIDEOS: ItemId = "a1b2c3d4-0000-0000-0000-000000000003".toItemId()
    val HOME_VIDEOS: ItemId = "a1b2c3d4-0000-0000-0000-000000000004".toItemId()

    /** The stored library of the movies of each [Movie.kind]. */
    val OF_MOVIE_KIND: Map<ItemKind, ItemId> =
        mapOf(
            ItemKind.MOVIE to MOVIES,
            ItemKind.MUSIC_VIDEO to MUSIC_VIDEOS,
            ItemKind.VIDEO to HOME_VIDEOS,
        )

    fun isStored(id: ItemId?): Boolean = id == SHOWS || id in OF_MOVIE_KIND.values
}
