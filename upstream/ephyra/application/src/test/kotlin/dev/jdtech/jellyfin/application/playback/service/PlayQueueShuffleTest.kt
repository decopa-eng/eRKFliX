package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.domain.catalog.model.Chapter
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.testing.FakeRoles
import dev.jdtech.jellyfin.testing.asItemIdOrNull
import dev.jdtech.jellyfin.testing.kotlinName
import java.util.UUID
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** CE (#638): shuffle (moved from `PlaylistManagerShuffleTest` in `player/local`, #970 step 17). */
class PlayQueueShuffleTest {
    private val seriesId = UUID.randomUUID().toString().toItemId()
    private val calls = mutableListOf<String>()
    private val chapters = listOf(Chapter(startPosition = 0L, name = "Opening"))

    @Test
    fun `shuffling a series queues episodes across regular seasons and starts from 0`() {
        val season0 = season(0)
        val season1 = season(1)
        val season2 = season(2)

        val epSpecial = episode(season0, 1)
        val ep1 = episode(season1, 1).copy(playbackPositionTicks = 50000000L)
        val ep2 = episode(season1, 2)
        val ep3 = episode(season2, 1)

        val showMap =
            mapOf(season0 to listOf(epSpecial), season1 to listOf(ep1, ep2), season2 to listOf(ep3))

        val queue = playQueue(fakeRepository(showMap))
        val initialItem = runBlocking {
            queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)
        }

        assertNotNull(initialItem)
        assertEquals(0L, initialItem.positionMs)
        assertTrue(initialItem.item.id in setOf(ep1.id, ep2.id, ep3.id))

        // Total queue count should be 3 (excluding season 0 specials when regular seasons exist)
        val upcoming = queue.upcomingItems()
        assertEquals(2, upcoming.size)
        val allQueuedIds = upcoming.map { it.id }.toSet() + initialItem.item.id
        assertEquals(setOf(ep1.id, ep2.id, ep3.id), allQueuedIds)
    }

    @Test
    fun `shuffling a series asks for its episodes once, not per season`() {
        val seasons = List(24) { season(it) }
        val showMap = seasons.associateWith { season -> List(5) { episode(season, it + 1) } }

        val queue = playQueue(fakeRepository(showMap))
        val initialItem = runBlocking {
            queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)
        }

        assertNotNull(initialItem)
        // One request for the episode list, not one per season.
        assertEquals(1, calls.count { it == "getEpisodes" })
        // Season 0 (Specials) is left out: 23 seasons of 5.
        assertEquals(115, 1 + queue.upcomingItems().size)
    }

    @Test
    fun `a shuffled series keeps going after the second episode`() {
        val seasons = List(4) { season(it + 1) }
        val showMap = seasons.associateWith { season -> List(5) { episode(season, it + 1) } }
        val queue = playQueue(fakeRepository(showMap))

        runBlocking {
            val first =
                queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)!!
            queue.setCurrent(first.item.id)
            val second = queue.nextItem()
            assertNotNull(second, message = "second")

            queue.setCurrent(second.id)
            assertNull(queue.previousItem(), message = "previous is already queued")
            val third = queue.nextItem()
            assertNotNull(third, message = "third")
        }
    }

    @Test
    fun `jumping to a queued episode of a series shuffle gets its chapters`() {
        val seasons = List(3) { season(it + 1) }
        val showMap = seasons.associateWith { season -> List(4) { episode(season, it + 1) } }
        val queue = playQueue(fakeRepository(showMap))

        runBlocking {
            queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)
            val later = queue.upcomingItems().last()

            val jumped = queue.jumpToItem(later.id)!!

            assertEquals(1, jumped.chapters.size)
        }
    }

    @Test
    fun `a shuffled episode is fetched in full once, however often it is converted`() {
        val seasons = List(2) { season(it + 1) }
        val showMap = seasons.associateWith { season -> List(4) { episode(season, it + 1) } }
        val queue = playQueue(fakeRepository(showMap))

        runBlocking {
            val first =
                queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)!!
            queue.setCurrent(first.item.id)
            val second = queue.nextItem()!!
            // A quality or audio switch rebuilds the item that is playing.
            val rebuilt = queue.again(second.id) { it }!!

            assertEquals(1, rebuilt.chapters.size)
            // The first item and the second, each once.
            assertEquals(2, calls.count { it == "getEpisode" })
        }
    }

    @Test
    fun `a series with only specials shuffles the specials`() {
        val specials = season(0)
        val showMap = mapOf(specials to List(3) { episode(specials, it + 1) })

        val queue = playQueue(fakeRepository(showMap))
        val initialItem = runBlocking {
            queue.startWith(itemId = seriesId, itemKind = ItemKind.SERIES, shuffle = true)
        }

        assertNotNull(initialItem)
        assertEquals(3, 1 + queue.upcomingItems().size)
    }

    @Test
    fun `shuffling a season queues only its episodes and starts from 0`() {
        val season1 = season(1)
        val season2 = season(2)
        val inSeason =
            List(10) { episode(season1, it + 1) }.map { it.copy(playbackPositionTicks = 50000000L) }
        val showMap = mapOf(season1 to inSeason, season2 to listOf(episode(season2, 1)))

        val queue = playQueue(fakeRepository(showMap)).apply { random = Random(638) }
        val initialItem = runBlocking {
            queue.startWith(itemId = season1.id, itemKind = ItemKind.SEASON, shuffle = true)
        }

        assertNotNull(initialItem)
        assertEquals(0L, initialItem.positionMs)
        val queued = listOf(initialItem.item.id) + queue.upcomingItems().map { it.id }
        assertEquals(inSeason.map { it.id }.toSet(), queued.toSet())
        assertEquals(inSeason.size, queued.size)
        // The seeded order differs from the season's own, so the queue really is shuffled.
        assertNotEquals(inSeason.map { it.id }, queued)
    }

    @Test
    fun `a season without shuffle plays in order from its first episode`() {
        val season1 = season(1)
        val inSeason = List(10) { episode(season1, it + 1) }
        val queue = playQueue(fakeRepository(mapOf(season1 to inSeason)))

        val initialItem = runBlocking {
            queue.startWith(itemId = season1.id, itemKind = ItemKind.SEASON)
        }

        val queued = listOf(initialItem!!.item.id) + queue.upcomingItems().map { it.id }
        assertEquals(inSeason.map { it.id }, queued)
    }

    private fun fakeRepository(show: Map<Season, List<Episode>>) =
        FakeRoles(ItemCatalog::class, PlaybackMedia::class) { _, method, args ->
            when (method.kotlinName) {
                "getSeasons" -> show.keys.toList()
                "getSeason" -> show.keys.first { it.id == args[0].asItemIdOrNull() }
                "getEpisodes" -> {
                    calls += "getEpisodes"
                    if (args[1] == null)
                        show.values.flatten().map { it.copy(chapters = emptyList()) }
                    else show.entries.first { it.key.id == args[1].asItemIdOrNull() }.value
                }
                "getEpisode" -> {
                    calls += "getEpisode"
                    show.values
                        .flatten()
                        .first { it.id == args[0].asItemIdOrNull() }
                        .copy(chapters = chapters)
                }
                "getPlaybackSources" -> listOf(source())
                else -> error("Unexpected call to ${method.kotlinName}")
            }
        }

    private fun season(number: Int) =
        Season(
            id = UUID.randomUUID().toString().toItemId(),
            name = "Season $number",
            seriesId = seriesId,
            seriesName = "Show",
            originalTitle = null,
            overview = "",
            sources = emptyList(),
            indexNumber = number,
            episodes = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            unplayedItemCount = null,
            images = ItemImages(),
        )

    private fun episode(season: Season, number: Int) =
        Episode(
            id = UUID.randomUUID().toString().toItemId(),
            name = "Episode $number",
            originalTitle = null,
            overview = "",
            indexNumber = number,
            indexNumberEnd = null,
            parentIndexNumber = season.indexNumber,
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            runtimeTicks = 100000000L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = seriesId,
            seriesName = "Show",
            seasonId = season.id,
            seasonName = season.name,
            communityRating = null,
            people = emptyList(),
            missing = false,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )

    private fun source() =
        ItemSource(
            id = "source".toMediaSourceId(),
            name = "Source",
            type = ItemSourceType.REMOTE,
            path = "http://server/video",
            size = 0L,
            mediaStreams = emptyList(),
        )
}
