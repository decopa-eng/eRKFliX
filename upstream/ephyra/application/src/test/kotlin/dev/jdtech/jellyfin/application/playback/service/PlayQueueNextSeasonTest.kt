package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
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
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * How the [PlayQueue] continues into the next season (moved from `PlaylistManagerNextSeasonTest` in
 * `player/local`, #970 step 17).
 */
class PlayQueueNextSeasonTest {
    private val seriesId = UUID.randomUUID().toString().toItemId()

    @Test
    fun `the last episode of a season is followed by the next season`() {
        val season1 = season(1)
        val season2 = season(2)
        val first = episode(season1, 1)
        val last = episode(season1, 2)
        val next = episode(season2, 1)
        val queue = playing(first, mapOf(season1 to listOf(first, last), season2 to listOf(next)))

        assertEquals(last.id, queue.nextAfter(first))
        assertEquals(next.id, queue.nextAfter(last))
    }

    @Test
    fun `playback keeps rolling over through later seasons`() {
        val season1 = season(1)
        val season2 = season(2)
        val season3 = season(3)
        val episode1 = episode(season1, 1)
        val episode2 = episode(season2, 1)
        val episode3 = episode(season3, 1)
        val queue =
            playing(
                episode1,
                mapOf(
                    season1 to listOf(episode1),
                    season2 to listOf(episode2),
                    season3 to listOf(episode3),
                ),
            )

        assertEquals(episode2.id, queue.nextAfter(episode1))
        assertEquals(episode3.id, queue.nextAfter(episode2))
    }

    @Test
    fun `seasons with only missing episodes are skipped`() {
        val season1 = season(1)
        val season2 = season(2)
        val season4 = season(4)
        val last = episode(season1, 1)
        val next = episode(season4, 1)
        val queue =
            playing(
                last,
                mapOf(
                    season1 to listOf(last),
                    season2 to listOf(episode(season2, 1, missing = true)),
                    season4 to listOf(next),
                ),
            )

        assertEquals(next.id, queue.nextAfter(last))
    }

    @Test
    fun `a special listed at the end of a season does not stop the rollover`() {
        val specials = season(0)
        val season1 = season(1)
        val season2 = season(2)
        val first = episode(season1, 1)
        val special = episode(specials, 1)
        val next = episode(season2, 1)
        // The server lists a special that airs after a season inside that season's episodes.
        val queue =
            playing(
                first,
                mapOf(
                    specials to listOf(special),
                    season1 to listOf(first, special),
                    season2 to listOf(next),
                ),
            )

        assertEquals(special.id, queue.nextAfter(first))
        assertEquals(next.id, queue.nextAfter(special))
    }

    @Test
    fun `specials do not roll over into season 1`() {
        val specials = season(0)
        val season1 = season(1)
        val special = episode(specials, 1)
        val queue =
            playing(
                special,
                mapOf(specials to listOf(special), season1 to listOf(episode(season1, 1))),
            )

        assertNull(queue.nextAfter(special))
    }

    @Test
    fun `the last episode of the last season ends playback`() {
        val season1 = season(1)
        val last = episode(season1, 1)
        val queue = playing(last, mapOf(season1 to listOf(last)))

        assertNull(queue.nextAfter(last))
    }

    /** A queue playing [start], from a server that lists [show] for each season. */
    private fun playing(start: Episode, show: Map<Season, List<Episode>>): PlayQueue {
        val queue = playQueue(fakeRepository(show))
        runBlocking { queue.startWith(start.id, ItemKind.EPISODE) }
        return queue
    }

    private fun PlayQueue.nextAfter(episode: Episode): ItemId? {
        setCurrent(episode.id)
        return runBlocking { nextItem() }?.id
    }

    private fun fakeRepository(show: Map<Season, List<Episode>>) =
        FakeRoles(ItemCatalog::class, PlaybackMedia::class) { _, method, args ->
            when (method.kotlinName) {
                "getEpisode" -> show.values.flatten().first { it.id == args[0].asItemIdOrNull() }
                "getSeasons" -> show.keys.toList()
                "getEpisodes" -> show.entries.first { it.key.id == args[1].asItemIdOrNull() }.value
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

    private fun episode(season: Season, number: Int, missing: Boolean = false) =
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
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = seriesId,
            seriesName = "Show",
            seasonId = season.id,
            seasonName = season.name,
            communityRating = null,
            people = emptyList(),
            missing = missing,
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
