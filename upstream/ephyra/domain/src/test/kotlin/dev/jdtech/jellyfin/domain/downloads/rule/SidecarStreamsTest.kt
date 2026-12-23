package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 8: which streams of a source are downloaded as files of their own (#573), and
 * which server stream a stored track is restarted from, as `DownloaderImpl` chose them before the
 * rules moved to `domain`.
 */
class SidecarStreamsTest {

    private val video = stream("Video", MediaStreamType.VIDEO)
    private val audio = stream("Audio", MediaStreamType.AUDIO)
    private val embeddedSubtitle = stream("Embedded", MediaStreamType.SUBTITLE)
    private val externalSubtitle = stream("External", MediaStreamType.SUBTITLE, external = true)
    private val externalAudio = stream("Commentary", MediaStreamType.AUDIO, external = true)

    private val streams = listOf(video, audio, embeddedSubtitle, externalSubtitle, externalAudio)

    @Test
    fun `an original download takes the external streams only, of any type`() {
        assertEquals(
            listOf(externalSubtitle, externalAudio),
            source(transcoded = false).sidecarStreams(),
        )
    }

    @Test
    fun `a transcoded download also takes every embedded subtitle`() {
        assertEquals(
            listOf(embeddedSubtitle, externalSubtitle, externalAudio),
            source(transcoded = true).sidecarStreams(),
        )
    }

    @Test
    fun `a source without streams has no tracks of its own`() {
        assertEquals(emptyList(), source(transcoded = true, streams = emptyList()).sidecarStreams())
    }

    @Test
    fun `a stored track matches the first server stream with its type, language, codec and title`() {
        val first = stream("Deutsch", MediaStreamType.SUBTITLE, path = "first")
        val second = stream("Deutsch", MediaStreamType.SUBTITLE, path = "second")

        val match =
            listOf(first, second).sidecarFor(MediaStreamType.SUBTITLE, "deu", "subrip", "Deutsch")

        assertEquals("first", match?.path)
    }

    @Test
    fun `a track that differs in any of the four has no match`() {
        val server = listOf(stream("Deutsch", MediaStreamType.SUBTITLE))

        assertNull(server.sidecarFor(MediaStreamType.AUDIO, "deu", "subrip", "Deutsch"))
        assertNull(server.sidecarFor(MediaStreamType.SUBTITLE, "eng", "subrip", "Deutsch"))
        assertNull(server.sidecarFor(MediaStreamType.SUBTITLE, "deu", "ass", "Deutsch"))
        assertNull(server.sidecarFor(MediaStreamType.SUBTITLE, "deu", "subrip", "German"))
    }

    private fun source(transcoded: Boolean, streams: List<MediaStream> = this.streams) =
        ItemSource(
            id = "source".toMediaSourceId(),
            name = "Original",
            type = ItemSourceType.REMOTE,
            path = "http://server/stream",
            size = 0L,
            mediaStreams = streams,
            transcoded = transcoded,
        )

    private fun stream(
        title: String,
        type: MediaStreamType,
        external: Boolean = false,
        path: String? = "http://server/$title",
    ) =
        MediaStream(
            title = title,
            displayTitle = null,
            language = "deu",
            type = type,
            codec = "subrip",
            profile = null,
            isExternal = external,
            path = path,
            channelLayout = null,
            videoRangeType = null,
            height = null,
            width = null,
            videoDoViTitle = null,
        )
}
