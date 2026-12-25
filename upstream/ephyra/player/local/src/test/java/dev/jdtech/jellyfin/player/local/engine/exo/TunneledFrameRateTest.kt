package dev.jdtech.jellyfin.player.local.engine.exo

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.jdtech.jellyfin.player.local.domain.ServerFrameRate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #1024: a tunneled stream whose video format has no frame rate (an mkv) gets the server's, so that
 * ExoPlayer votes for it on the surface; everything else reads what it read before.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34])
class TunneledFrameRateTest {

    private val mkvVideo = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()

    @Test
    fun `a tunneled video format without a frame rate reads the server's`() {
        val holder = read(frameRateStream(FormatStream(mkvVideo), tunneling = true, fps = 23.976f))

        assertEquals(23.976f, holder.format!!.frameRate)
    }

    @Test
    fun `without tunneling the stream is the player's own`() {
        val stream = FormatStream(mkvVideo)

        assertSame(stream, frameRateStream(stream, tunneling = false, fps = 23.976f))
    }

    @Test
    fun `an unknown or zero rate hands over nothing`() {
        val stream = FormatStream(mkvVideo)

        assertSame(stream, frameRateStream(stream, tunneling = true, fps = null))
        assertSame(stream, frameRateStream(stream, tunneling = true, fps = 0f))
        assertSame(mkvVideo, mkvVideo.withFrameRate(Float.NaN))
    }

    @Test
    fun `a format with a frame rate keeps it`() {
        // HLS and mp4 name the rate: their vote stays as it is.
        val hlsVideo = mkvVideo.buildUpon().setFrameRate(23.98f).build()

        val holder = read(frameRateStream(FormatStream(hlsVideo), tunneling = true, fps = 25f))

        assertSame(hlsVideo, holder.format)
    }

    @Test
    fun `an audio format is left alone`() {
        val audio = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()

        assertSame(audio, audio.withFrameRate(23.976f))
    }

    @Test
    fun `the rate is the one of the item the period belongs to`() {
        val tagged = timeline(ServerFrameRate(23.976f))
        val untagged = timeline(null)

        assertEquals(23.976f, tagged.serverFrameRate(tagged.getUidOfPeriod(0)))
        assertNull(untagged.serverFrameRate(untagged.getUidOfPeriod(0)))
        assertNull(tagged.serverFrameRate(Any()))
    }

    private fun timeline(tag: Any?) =
        SinglePeriodTimeline(
            /* durationUs= */ 1_000_000L,
            /* isSeekable= */ true,
            /* isDynamic= */ false,
            /* useLiveConfiguration= */ false,
            /* manifest= */ null,
            MediaItem.Builder().setUri("http://server/video.mkv").setTag(tag).build(),
        )

    private fun read(stream: SampleStream): FormatHolder {
        val holder = FormatHolder()
        val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED)
        assertEquals(C.RESULT_FORMAT_READ, stream.readData(holder, buffer, 0))
        return holder
    }

    /** A stream that reads [format] and nothing else. */
    private class FormatStream(private val format: Format) : SampleStream {
        override fun isReady() = true

        override fun maybeThrowError() = Unit

        override fun readData(
            formatHolder: FormatHolder,
            buffer: DecoderInputBuffer,
            readFlags: Int,
        ): Int {
            formatHolder.format = format
            return C.RESULT_FORMAT_READ
        }

        override fun skipData(positionUs: Long) = 0
    }

    @Test
    fun `nonfinite server rate never changes the tunneled stream or format`() {
        val stream = FormatStream(mkvVideo)
        for (fps in listOf(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN)) {
            assertSame(stream, frameRateStream(stream, tunneling = true, fps = fps))
            assertSame(mkvVideo, mkvVideo.withFrameRate(fps))
        }
    }

    @Test
    fun `nonfinite container rate can be filled only by valid server evidence`() {
        val invalid = mkvVideo.buildUpon().setFrameRate(Float.POSITIVE_INFINITY).build()
        assertEquals(24f, invalid.withFrameRate(24f).frameRate)
        assertSame(invalid, invalid.withFrameRate(Float.POSITIVE_INFINITY))
    }
}
