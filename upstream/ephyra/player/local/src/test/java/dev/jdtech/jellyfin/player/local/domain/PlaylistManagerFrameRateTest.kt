package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.playback.port.SeriesTrackPreferences
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemKind
import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import dev.jdtech.jellyfin.testing.FakeRoles
import dev.jdtech.jellyfin.testing.kotlinName
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** CE (#1024): the frame rate of the video stream, which a tunneled mkv votes with in ExoPlayer. */
class PlaylistManagerFrameRateTest {
    private val episode = episode()

    @Test
    fun `a direct stream carries the server's frame rate`() {
        assertEquals(23.976f, playerItem(remote(frameRate = 23.976f)).videoFrameRate)
    }

    @Test
    fun `an unknown or zero rate is none`() {
        assertNull(playerItem(remote(frameRate = null)).videoFrameRate)
        assertNull(playerItem(remote(frameRate = 0f)).videoFrameRate)
    }

    @Test
    fun `a transcode carries none`() {
        // The HLS stream names its own rate, which may not be the file's (deinterlacing).
        val item = playerItem(remote(frameRate = 23.976f).copy(transcoded = true))

        assertNull(item.videoFrameRate)
    }

    private fun playerItem(source: ItemSource): PlayerItem {
        val manager = playlistManager(fakeRepository(listOf(source)))
        return runBlocking { manager.getInitialItem(episode.id, ItemKind.EPISODE) }!!
    }

    private fun fakeRepository(sources: List<ItemSource>) =
        FakeRoles(ItemCatalog::class, SeriesTrackPreferences::class, PlaybackMedia::class) {
            _,
            method,
            _ ->
            when (method.kotlinName) {
                "getEpisode" -> episode
                "getPlaybackSources" -> sources
                else -> null
            }
        }

    private fun remote(frameRate: Float?) =
        ItemSource(
            id = "source".toMediaSourceId(),
            name = "Source",
            type = ItemSourceType.REMOTE,
            path = "http://server/video",
            size = 0L,
            mediaStreams = listOf(video(frameRate)),
        )

    private fun video(frameRate: Float?) =
        MediaStream(
            title = "",
            displayTitle = null,
            language = "",
            type = MediaStreamType.VIDEO,
            codec = "h264",
            profile = null,
            isExternal = false,
            path = null,
            channelLayout = null,
            videoRangeType = null,
            height = 1080,
            width = 1920,
            videoDoViTitle = null,
            frameRate = frameRate,
        )

    private fun episode() =
        Episode(
            id = UUID.randomUUID().toString().toItemId(),
            name = "Episode 1",
            originalTitle = null,
            overview = "",
            indexNumber = 1,
            indexNumberEnd = null,
            parentIndexNumber = 1,
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = UUID.randomUUID().toString().toItemId(),
            seriesName = "Show",
            seasonId = UUID.randomUUID().toString().toItemId(),
            seasonName = "Season 1",
            communityRating = null,
            people = emptyList(),
            missing = false,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )
}
