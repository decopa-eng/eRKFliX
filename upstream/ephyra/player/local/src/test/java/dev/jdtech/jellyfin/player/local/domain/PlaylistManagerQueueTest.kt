package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.playback.port.SeriesTrackPreferences
import dev.jdtech.jellyfin.domain.catalog.model.Chapter
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.ItemTrickplayInfo
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.testing.FakeRoles
import dev.jdtech.jellyfin.testing.asItemIdOrNull
import dev.jdtech.jellyfin.testing.kotlinName
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * #970 (step 17): what `PlaylistManager` makes of the queue's items. The queue's own rules are
 * `PlayQueueTest`'s in `application`; these were pinned with them before the move and stay for the
 * part that is the player's: the position each item starts at, a stream that fails to resolve, and
 * a switch of an item that is not queued. Since the review of PR 1139 also what a `PlayerItem`
 * carries of its item: the trickplay of the played source, and the chapters.
 */
class PlaylistManagerQueueTest {
    private val seriesId = UUID.randomUUID().toString().toItemId()
    private val season1 = season(1)
    private val season2 = season(2)
    private val first = episode(season1, 1)
    private val second = episode(season1, 2)
    // With a resume position, so a jump that resumed instead of starting over would show.
    private val third = episode(season1, 3).copy(playbackPositionTicks = 30_000_000L)
    private val nextSeason = episode(season2, 1)
    private val movie = movie()
    private val calls = mutableListOf<String>()

    private var seasons = listOf(season1)
    private var nextUp = emptyList<Episode>()
    private var episodeListFailures = 0
    private val sourceFailures = mutableMapOf<ItemId, Int>()

    @Test
    fun `an item carries the trickplay of the source that plays and its chapters`() = runBlocking {
        val withDetails =
            first.copy(
                trickplayInfo =
                    mapOf(
                        "other".toMediaSourceId() to trickplay(width = 640),
                        "source".toMediaSourceId() to trickplay(width = 320),
                    ),
                chapters = listOf(Chapter(0L, "Opening"), Chapter(60_000L, "Part One")),
            )
        val manager = manager(episodeOverride = withDetails)

        val item = manager.getInitialItem(first.id, ItemKind.EPISODE)!!

        assertEquals("source".toMediaSourceId(), item.mediaSourceId)
        assertEquals(320, item.trickplayInfo?.width)
        assertEquals(listOf("Opening", "Part One"), item.chapters.map { it.name })
        assertEquals(listOf(0L, 60_000L), item.chapters.map { it.startPosition })
    }

    @Test
    fun `a neighbour is handed out once`() = runBlocking {
        val manager = manager()
        manager.getInitialItem(second.id, ItemKind.EPISODE)

        assertEquals(third.id, manager.getNextPlayerItem()?.itemId)
        assertNull(manager.getNextPlayerItem(), "the next item again")
        assertEquals(first.id, manager.getPreviousPlayerItem()?.itemId)
        assertNull(manager.getPreviousPlayerItem(), "the previous item again")
    }

    @Test
    fun `a neighbour whose stream failed is handed out on the next lookup`() = runBlocking {
        val manager = manager()
        manager.getInitialItem(second.id, ItemKind.EPISODE)
        sourceFailures[third.id] = 1

        assertNull(manager.getNextPlayerItem(), "the failed lookup")
        assertEquals(third.id, manager.getNextPlayerItem()?.itemId)
    }

    @Test
    fun `a jump starts the item over and hands out its neighbours again`() = runBlocking {
        val manager = manager()
        manager.getInitialItem(first.id, ItemKind.EPISODE)
        manager.getNextPlayerItem()

        val jumped = manager.jumpTo(third.id)

        assertEquals(third.id, jumped?.itemId)
        assertEquals(0L, jumped?.playbackPosition)
        assertEquals(emptyList(), manager.upcomingItems())
        assertEquals(second.id, manager.getPreviousPlayerItem()?.itemId)
    }

    @Test
    fun `an item that is not queued is not asked for again on a switch`() = runBlocking {
        val manager = manager()
        val start = manager.getInitialItem(first.id, ItemKind.EPISODE)!!
        val other = start.copy(itemId = movie.id)
        val asked = calls.count { it == "getPlaybackSources" }

        assertSame(other, manager.recreatePlayerItem(other))
        assertEquals(asked, calls.count { it == "getPlaybackSources" })
    }

    @Test
    fun `an item starts at its resume position, or at 0 from the beginning`() = runBlocking {
        val resumed = first.copy(playbackPositionTicks = 50_000_000L)
        val manager = manager(episodeOverride = resumed)

        assertEquals(5_000L, manager.getInitialItem(first.id, ItemKind.EPISODE)?.playbackPosition)
        assertEquals(
            0L,
            manager
                .getInitialItem(first.id, ItemKind.EPISODE, startFromBeginning = true)
                ?.playbackPosition,
        )
        assertEquals(1_000L, manager.getInitialItem(movie.id, ItemKind.MOVIE)?.playbackPosition)
    }

    private fun manager(episodeOverride: Episode? = null): PlaylistManager {
        val all = listOf(first, second, third, nextSeason)
        val episodes = { id: Any? ->
            all.first { it.id == id.asItemIdOrNull() }
                .let { if (it.id == episodeOverride?.id) episodeOverride else it }
        }
        val repository =
            FakeRoles(ItemCatalog::class, SeriesTrackPreferences::class, PlaybackMedia::class) {
                _,
                method,
                args ->
                calls += method.kotlinName
                when (method.kotlinName) {
                    "getMovie" -> movie
                    "getEpisode" -> episodes(args[0])
                    "getSeason" ->
                        listOf(season1, season2).first { it.id == args[0].asItemIdOrNull() }
                    "getSeasons" -> seasons
                    "getNextUp" -> nextUp
                    "getEpisodes" -> {
                        if (episodeListFailures > 0) {
                            episodeListFailures--
                            error("episode list failed")
                        }
                        when (args[1].asItemIdOrNull()) {
                            season1.id -> listOf(first, second, third)
                            season2.id -> listOf(nextSeason)
                            else -> all
                        }
                    }
                    "getPlaybackSources" -> {
                        val id = args[0].asItemIdOrNull()!!
                        val left = sourceFailures[id] ?: 0
                        if (left > 0) {
                            sourceFailures[id] = left - 1
                            error("sources failed")
                        }
                        listOf(source())
                    }
                    "getSeriesTrackPreferences" -> emptyList<Any>()
                    else -> error("Unexpected call to ${method.kotlinName}")
                }
            }
        return playlistManager(repository)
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
            runtimeTicks = 100_000_000L,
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

    private fun movie() =
        Movie(
            id = UUID.randomUUID().toString().toItemId(),
            name = "Movie",
            originalTitle = null,
            overview = "",
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            runtimeTicks = 100_000_000L,
            playbackPositionTicks = 10_000_000L,
            premiereDate = null,
            people = emptyList(),
            genres = emptyList(),
            communityRating = null,
            officialRating = null,
            status = "",
            productionYear = null,
            endDate = null,
            trailer = null,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )

    private fun trickplay(width: Int) =
        ItemTrickplayInfo(width, width * 9 / 16, 10, 10, 9, 10_000, 892)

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
