package dev.jdtech.jellyfin.models

import android.app.Application
import dev.jdtech.jellyfin.domain.catalog.model.CollectionType
import dev.jdtech.jellyfin.domain.catalog.model.Folder
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.server.jellyfin.mappers.MapperContext
import dev.jdtech.jellyfin.server.jellyfin.mappers.toItem
import dev.jdtech.jellyfin.server.jellyfin.mappers.toMovie
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** CE (#671): the items of Home Videos & Photos and Music Videos libraries. */
// Robolectric for android.net.Uri, which the image mapping uses.
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class VideoLibraryItemTest {
    private val context =
        MapperContext("https://jf.example") { _, _ -> throw NotImplementedError("streamUrl") }

    private fun map(type: BaseItemKind, canDownload: Boolean = true): Item? = runBlocking {
        BaseItemDto(id = UUID.randomUUID(), type = type, name = "Item", canDownload = canDownload)
            .toItem(context, emptyMap())
    }

    @Test
    fun `both library types are known and shown`() {
        assertEquals(CollectionType.HomeVideos, CollectionType.fromString("homevideos"))
        assertEquals(CollectionType.MusicVideos, CollectionType.fromString("musicvideos"))
        assertTrue(CollectionType.HomeVideos in CollectionType.supported)
        assertTrue(CollectionType.MusicVideos in CollectionType.supported)
    }

    @Test
    fun `only the new library types narrow their Latest row`() {
        assertEquals(listOf(ItemKind.VIDEO), CollectionType.HomeVideos.latestItemTypes)
        assertEquals(listOf(ItemKind.MUSIC_VIDEO), CollectionType.MusicVideos.latestItemTypes)
        assertNull(CollectionType.Movies.latestItemTypes)
        assertNull(CollectionType.TvShows.latestItemTypes)
        assertNull(CollectionType.Mixed.latestItemTypes)
    }

    @Test
    fun `a home video and a music video map to a movie`() {
        assertTrue(map(BaseItemKind.VIDEO) is Movie)
        assertTrue(map(BaseItemKind.MUSIC_VIDEO) is Movie)
    }

    @Test
    fun `a home video and a music video keep their kind, a movie and a trailer are movies`() {
        assertEquals(ItemKind.VIDEO, (map(BaseItemKind.VIDEO) as Movie).kind)
        assertEquals(ItemKind.MUSIC_VIDEO, (map(BaseItemKind.MUSIC_VIDEO) as Movie).kind)
        assertEquals(ItemKind.MOVIE, (map(BaseItemKind.MOVIE) as Movie).kind)
        val trailer = runBlocking {
            BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.TRAILER, name = "Trailer")
                .toMovie(context, emptyMap())
        }
        assertEquals(ItemKind.MOVIE, trailer.kind)
    }

    @Test
    fun `a folder with a photo in it maps to a folder`() {
        assertTrue(map(BaseItemKind.PHOTO_ALBUM) is Folder)
    }

    @Test
    fun `a photo maps to nothing`() {
        assertNull(map(BaseItemKind.PHOTO))
    }

    @Test
    fun `a movie, a home video and a music video can be downloaded`() {
        assertTrue(map(BaseItemKind.MOVIE)!!.canDownload)
        assertTrue(map(BaseItemKind.VIDEO)!!.canDownload)
        assertTrue(map(BaseItemKind.MUSIC_VIDEO)!!.canDownload)
    }

    @Test
    fun `none of them can be downloaded when the server says no`() {
        assertFalse(map(BaseItemKind.MOVIE, canDownload = false)!!.canDownload)
        assertFalse(map(BaseItemKind.VIDEO, canDownload = false)!!.canDownload)
        assertFalse(map(BaseItemKind.MUSIC_VIDEO, canDownload = false)!!.canDownload)
    }

    @Test
    fun `a trailer mapped as an extra cannot be downloaded`() = runBlocking {
        val trailer =
            BaseItemDto(
                    id = UUID.randomUUID(),
                    type = BaseItemKind.TRAILER,
                    name = "Trailer",
                    canDownload = true,
                )
                .toMovie(context, emptyMap())
        assertFalse(trailer.canDownload)
    }
}
