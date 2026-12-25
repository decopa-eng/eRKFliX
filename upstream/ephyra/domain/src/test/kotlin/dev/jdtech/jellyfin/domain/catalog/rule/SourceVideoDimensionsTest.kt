package dev.jdtech.jellyfin.domain.catalog.rule

import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class SourceVideoDimensionsTest {
    private fun stream(width: Int?, height: Int?, type: MediaStreamType = MediaStreamType.VIDEO) =
        MediaStream("",null,"",type,"h264",null,false,null,null,null,height,width,null)

    private fun source(vararg streams: MediaStream) =
        ItemSource("version".toMediaSourceId(),"4K title",ItemSourceType.REMOTE,"",0,streams.toList())

    @Test fun `reports actual coded dimensions not a quality tier`() {
        for ((width,height) in listOf(1280 to 720,1920 to 1080,2560 to 1440,3840 to 2160,1920 to 800,1080 to 1920))
            assertEquals(SourceVideoDimensions(width,height),reportedSourceVideoDimensions(source(stream(width,height))))
    }

    @Test fun `absent or invalid metadata never invents resolution from name or bitrate`() {
        assertNull(reportedSourceVideoDimensions(source().copy(bitrate=120_000_000)))
        for ((width,height) in listOf(null to 1080,1920 to null,0 to 1080,1920 to -1))
            assertNull(reportedSourceVideoDimensions(source(stream(width,height))))
    }

    @Test fun `nonvideo streams do not affect the single video result`() {
        val v = stream(1920,1080)
        assertEquals(SourceVideoDimensions(1920,1080),
            reportedSourceVideoDimensions(source(stream(800,800,MediaStreamType.EMBEDDED_IMAGE),v,stream(null,null,MediaStreamType.AUDIO))))
        assertNull(reportedSourceVideoDimensions(source(stream(800,800,MediaStreamType.EMBEDDED_IMAGE))))
    }

    @Test fun `multiple video streams are not a uniquely identified representation`() {
        assertNull(reportedSourceVideoDimensions(source(stream(1920,1080),stream(3840,2160))))
        assertNull(reportedSourceVideoDimensions(source(stream(1920,1080),stream(1920,1080))))
    }

    @Test fun `transcode flag does not turn source metadata into output dimensions`() {
        assertEquals(SourceVideoDimensions(3840,2160),
            reportedSourceVideoDimensions(source(stream(3840,2160)).copy(transcoded=true,transcodeBitrate=720_000)))
    }
}
