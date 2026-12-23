package dev.jdtech.jellyfin.film.presentation

import dev.jdtech.jellyfin.core.Constants
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.common.model.toItemId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/** CE (#1076): favourites and downloads list each kind of movie in a section of its own. */
class MovieSectionsTest {
    private val film = dummyMovie.copy(id = "00000000-0000-0000-0000-000000000001".toItemId())
    private val clip =
        dummyMovie.copy(
            id = "00000000-0000-0000-0000-000000000002".toItemId(),
            kind = ItemKind.MUSIC_VIDEO,
        )
    private val home =
        dummyMovie.copy(
            id = "00000000-0000-0000-0000-000000000003".toItemId(),
            kind = ItemKind.VIDEO,
        )
    private val all = listOf(film, clip, home)

    @Test
    fun `each kind gets its own section with only that kind`() {
        val movies = movieSection(ItemKind.MOVIE, all)!!
        val clips = movieSection(ItemKind.MUSIC_VIDEO, all)!!
        val homes = movieSection(ItemKind.VIDEO, all)!!

        assertEquals(Constants.FAVORITE_TYPE_MOVIES to listOf(film), movies.id to movies.items)
        assertEquals(Constants.FAVORITE_TYPE_MUSIC_VIDEOS to listOf(clip), clips.id to clips.items)
        assertEquals(Constants.FAVORITE_TYPE_HOME_VIDEOS to listOf(home), homes.id to homes.items)
    }

    @Test
    fun `a kind with no items has no section`() {
        assertNull(movieSection(ItemKind.MUSIC_VIDEO, listOf(film)))
    }
}
