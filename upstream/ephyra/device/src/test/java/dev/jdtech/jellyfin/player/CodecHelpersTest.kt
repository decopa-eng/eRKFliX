package dev.jdtech.jellyfin.player

import android.media.MediaCodecInfo.CodecProfileLevel
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/** The codec and profile names the probe gives a decoder's capabilities. */
class CodecHelpersTest {

    @Test
    fun `av1 decoder profiles are mapped`() {
        // #1029: AV1 fell through to no profile, so the export listed "av1": [].
        assertEquals(
            "Main 8",
            CodecHelpers.getVideoProfile("av1", CodecProfileLevel.AV1ProfileMain8),
        )
        assertEquals(
            "Main 10",
            CodecHelpers.getVideoProfile("av1", CodecProfileLevel.AV1ProfileMain10),
        )
        assertEquals(
            "Main 10 HDR10",
            CodecHelpers.getVideoProfile("av1", CodecProfileLevel.AV1ProfileMain10HDR10),
        )
        assertEquals(
            "Main 10 HDR10+",
            CodecHelpers.getVideoProfile("av1", CodecProfileLevel.AV1ProfileMain10HDR10Plus),
        )
    }

    @Test
    fun `av1 levels are the server's seq_level_idx`() {
        assertEquals(0, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level2))
        assertEquals(1, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level21))
        assertEquals(8, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level4))
        assertEquals(13, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level51))
        assertEquals(15, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level53))
        assertEquals(23, CodecHelpers.getVideoLevel("av1", CodecProfileLevel.AV1Level73))
    }

    @Test
    fun `h264 levels are the server's level_idc`() {
        // #1061: whole levels were 1 to 5, so 1.3 (13) ranked above 4 and a decoder at 4.0 would
        // have been capped below 3.0 streams (30).
        assertEquals(10, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel1))
        assertEquals(30, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel3))
        assertEquals(40, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel4))
        assertEquals(41, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel41))
        assertEquals(51, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel51))
        assertEquals(52, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel52))
        assertEquals(62, CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel62))
        assertNull(CodecHelpers.getVideoLevel("h264", CodecProfileLevel.AVCLevel1b))
    }

    @Test
    fun `hevc levels are thirty times the level, in either tier`() {
        assertEquals(153, CodecHelpers.getVideoLevel("hevc", CodecProfileLevel.HEVCMainTierLevel51))
        assertEquals(156, CodecHelpers.getVideoLevel("hevc", CodecProfileLevel.HEVCHighTierLevel52))
        assertEquals(183, CodecHelpers.getVideoLevel("hevc", CodecProfileLevel.HEVCMainTierLevel61))
    }

    @Test
    fun `codecs without the server's numbering have no level`() {
        assertNull(CodecHelpers.getVideoLevel("vp9", CodecProfileLevel.VP9Level51))
        assertNull(CodecHelpers.getVideoLevel("mpeg2video", CodecProfileLevel.MPEG2LevelHL))
        assertNull(CodecHelpers.getVideoLevel("vp8", CodecProfileLevel.VP8Level_Version0))
    }

    @Test
    fun `an unknown av1 profile maps to nothing`() {
        assertNull(CodecHelpers.getVideoProfile("av1", 0x40000))
    }

    @Test
    fun `av1 is the codec of its mime type`() {
        assertEquals("av1", CodecHelpers.getVideoCodec("video/av01"))
    }
}
