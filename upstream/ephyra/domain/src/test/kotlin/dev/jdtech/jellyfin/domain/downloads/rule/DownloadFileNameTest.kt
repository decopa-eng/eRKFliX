package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.common.model.MediaStreamId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 8: the extension of a downloaded video and the name of an external track's
 * file, as `DownloaderImpl` made them before the rules moved to `domain`.
 */
class DownloadFileNameTest {

    @Test
    fun `the extension of a stream URL is its path's, in lower case, without the query`() {
        assertEquals("mkv", guessExtension("http://server/Videos/1/stream.MKV?static=true&a=b.mp4"))
        assertEquals("mp4", guessExtension("http://server/Videos/1/stream.mp4"))
        assertEquals("ts", guessExtension("http://server/Videos/1/stream.ts?x=1"))
    }

    @Test
    fun `a missing, long or odd extension is mkv`() {
        assertEquals("mkv", guessExtension("http://server/Videos/1/stream"))
        assertEquals("mkv", guessExtension("http://server/Videos/1/stream.abcdef"))
        assertEquals("mkv", guessExtension("http://server/Videos/1/stream.m-v"))
        assertEquals("mkv", guessExtension("http://server/Videos/1/stream.?static=true"))
    }

    @Test
    fun `a track's file has the title, the source, the stream and the URL's extension`() {
        val stream = MediaStreamId.random()

        val name =
            sidecarFileName(
                "Movie: Part 1",
                "source".toMediaSourceId(),
                stream,
                "http://server/Videos/1/Subtitles/3/Stream.srt",
            )

        assertEquals("Movie Part 1.source.$stream.srt", name)
    }

    @Test
    fun `a track URL without a short extension gives a sub file`() {
        val stream = MediaStreamId.random()
        val source = "source".toMediaSourceId()

        assertEquals("M.source.$stream.sub", sidecarFileName("M", source, stream, "http://s/x"))
        assertEquals(
            "M.source.$stream.sub",
            sidecarFileName("M", source, stream, "http://s/Stream.subrip"),
        )
        // The whole URL counts, query included: the last dot decides.
        assertEquals("M.source.$stream.0", sidecarFileName("M", source, stream, "http://s/a?v=1.0"))
    }

    @Test
    fun `a long title is cut so the track's name fits in 255 bytes`() {
        val stream = MediaStreamId.random()

        val name = sidecarFileName("é".repeat(300), "source".toMediaSourceId(), stream, "x.srt")

        assertTrue("$name.download".toByteArray(Charsets.UTF_8).size <= 255, name)
        assertTrue(name.startsWith("é".repeat(75) + "."), name)
    }

    @Test
    fun `an empty or illegal title is Unknown`() {
        val stream = MediaStreamId.random()

        assertEquals(
            "Unknown.source.$stream.srt",
            sidecarFileName("<>:|", "source".toMediaSourceId(), stream, "x.srt"),
        )
    }
}
