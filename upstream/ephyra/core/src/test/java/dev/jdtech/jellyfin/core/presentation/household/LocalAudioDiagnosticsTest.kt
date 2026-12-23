package dev.jdtech.jellyfin.core.presentation.household

import android.media.AudioDeviceInfo
import android.media.AudioFormat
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
    fun digitalOutputTypesAreKeptDistinct() {
        assertEquals("HDMI", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI))
        assertEquals("ARC", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI_ARC))
        assertEquals("eARC", digitalOutputLabel(AudioDeviceInfo.TYPE_HDMI_EARC))
        assertNull(digitalOutputLabel(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertNull(digitalOutputLabel(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    }
}
