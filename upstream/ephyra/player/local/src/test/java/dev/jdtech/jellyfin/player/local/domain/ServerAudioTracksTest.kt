package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType
import dev.jdtech.jellyfin.domain.playback.rule.TrackCandidate
import dev.jdtech.jellyfin.domain.playback.rule.matchSeriesTrack
import dev.jdtech.jellyfin.domain.playback.rule.seriesTrackChoice
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * CE (#580, #596): the server's audio streams of a file as the audio dialog lists them. The index a
 * remembered choice asks for is `TranscodeAudioTest`'s in `application` (#970, step 16).
 */
class ServerAudioTracksTest {

    private fun track(language: String?, title: String? = null) = TrackCandidate(language, title)

    private fun stream(
        index: Int?,
        language: String,
        title: String = "",
        type: MediaStreamType = MediaStreamType.AUDIO,
        external: Boolean = false,
    ) =
        MediaStream(
            title = title,
            displayTitle = null,
            language = language,
            type = type,
            codec = "aac",
            profile = null,
            isExternal = external,
            path = null,
            channelLayout = null,
            videoRangeType = null,
            height = null,
            width = null,
            videoDoViTitle = null,
            index = index,
        )

    @Test
    fun `the audio dialog of a transcode lists the file's own audio streams in order`() {
        val streams =
            listOf(
                stream(0, "", type = MediaStreamType.VIDEO),
                stream(1, "eng", "English"),
                stream(2, "nld", external = true),
                stream(null, "deu"),
                stream(3, "nld", ""),
                stream(4, "nld", type = MediaStreamType.SUBTITLE),
            )
        val tracks = serverAudioTracks(streams)
        assertEquals(listOf(1, 3), tracks.map { it.index })
        assertEquals(listOf("English", null), tracks.map { it.title })
        assertEquals(listOf("eng", "nld"), tracks.map { it.language })
    }

    @Test
    fun `a pick made in the audio dialog of a transcode is found among the player's tracks`() {
        // #596: the server says "nld", ExoPlayer "nl", mpv "dut".
        val server =
            serverAudioTracks(listOf(stream(1, "eng", "English"), stream(2, "nld", "Dutch")))
        val pick = seriesTrackChoice(server.map { TrackCandidate(it.language, it.title) }, 1)!!
        assertEquals(
            1,
            matchSeriesTrack(pick, listOf(track("en", "English"), track("nl", "Dutch"))),
        )
        assertEquals(1, matchSeriesTrack(pick, listOf(track("eng"), track("dut"))))
    }
}
