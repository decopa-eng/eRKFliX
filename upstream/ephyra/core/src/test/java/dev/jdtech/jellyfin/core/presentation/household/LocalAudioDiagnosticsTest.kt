package dev.jdtech.jellyfin.core.presentation.household

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalAudioDiagnosticsTest {
    @Test
    fun losslessCodecLabelsDoNotInventObjectAudioEvidence() {
        assertEquals("TrueHD", advertisedEncodingLabel(AudioFormat.ENCODING_DOLBY_TRUEHD))
        assertEquals("DTS-HD", advertisedEncodingLabel(AudioFormat.ENCODING_DTS_HD))
        assertEquals("E-AC-3 JOC", advertisedEncodingLabel(AudioFormat.ENCODING_E_AC3_JOC))
        assertNull(advertisedEncodingLabel(AudioFormat.ENCODING_PCM_16BIT))
        assertNull(advertisedEncodingLabel(-100))
    }

    @Test
    fun directCapabilityNeverConfusesOffloadWithBitstream() {
        val bitstream = AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED
        val offload = AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED
        assertEquals(DirectBitstreamQuery.AVAILABLE, directBitstreamResult(bitstream))
        assertEquals(DirectBitstreamQuery.AVAILABLE, directBitstreamResult(bitstream or offload))
        assertEquals(DirectBitstreamQuery.NOT_REPORTED, directBitstreamResult(offload))
        assertEquals(DirectBitstreamQuery.NOT_REPORTED, directBitstreamResult(0))
        assertEquals(DirectBitstreamQuery.UNKNOWN, directBitstreamResult(null))
        assertEquals(DirectBitstreamQuery.UNKNOWN, directBitstreamResult(-1))
    }

    @Test
    fun directQueriesDoNotGuessProfilesOrChannelLayouts() {
        assertEquals(AudioFormat.ENCODING_AC3, directQueryEncoding("audio/ac3"))
        assertEquals(AudioFormat.ENCODING_E_AC3, directQueryEncoding("audio/eac3"))
        assertEquals(AudioFormat.ENCODING_E_AC3_JOC, directQueryEncoding("audio/eac3-joc"))
        assertEquals(AudioFormat.ENCODING_DOLBY_TRUEHD, directQueryEncoding("audio/true-hd"))
        assertEquals(AudioFormat.ENCODING_DTS, directQueryEncoding("audio/vnd.dts"))
        assertNull(directQueryEncoding("audio/vnd.dts.hd"))
        assertNull(directQueryEncoding("audio/mp4a-latm"))
        assertNull(directQueryEncoding(null))
        assertEquals(AudioFormat.CHANNEL_OUT_5POINT1, directQueryChannelMask(6))
        assertEquals(AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, directQueryChannelMask(8))
        assertNull(directQueryChannelMask(7))
        assertNull(directQueryChannelMask(-1))
    }

    @Test
    fun digitalOutputTypesAreKeptDistinct() {
        assertEquals("HDMI", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI))
        assertEquals("ARC", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI_ARC))
        assertEquals("eARC", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI_EARC))
        assertNull(digitalOutputLabel(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertNull(digitalOutputLabel(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    }
}
