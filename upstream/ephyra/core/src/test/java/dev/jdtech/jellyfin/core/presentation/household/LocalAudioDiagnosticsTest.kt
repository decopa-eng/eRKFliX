package dev.jdtech.jellyfin.core.presentation.household

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@OptIn(UnstableApi::class)
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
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

    private fun audio(mime: String) = Format.Builder().setSampleMimeType(mime)
        .setChannelCount(6).setSampleRate(48000).build()

    private fun group(id: String, formats: List<Format>, selected: BooleanArray,
        support: IntArray = IntArray(formats.size) { C.FORMAT_HANDLED }) =
        Tracks.Group(TrackGroup(id, *formats.toTypedArray()), false, support, selected)

    @Test
    fun selectedAudioMustBeUniqueAndSupported() {
        val ac3 = audio("audio/ac3")
        val eac3 = audio("audio/eac3")
        val first = group("a", listOf(ac3), booleanArrayOf(true))
        val other = group("b", listOf(eac3), booleanArrayOf(false))
        assertEquals(ac3, selectedAudioFormat(Tracks(listOf(first, other))))
        assertNull(selectedAudioFormat(Tracks(listOf(other))))
        assertNull(selectedAudioFormat(Tracks(listOf(first,
            group("b", listOf(eac3), booleanArrayOf(true))))))
        assertNull(selectedAudioFormat(Tracks(listOf(
            group("adaptive", listOf(ac3, eac3), booleanArrayOf(true, true))))))
        assertNull(selectedAudioFormat(Tracks(listOf(
            group("unsupported", listOf(ac3), booleanArrayOf(true), intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE))))))
    }

    @Test
    fun anticipatedRouteNeverGuessesFromEmptyOrFailedQuery() {
        assertNull(anticipatedRouteLabels(null))
        assertNull(anticipatedRouteLabels(emptyList()))
        assertEquals(listOf("eARC"), anticipatedRouteLabels(listOf(AudioDeviceInfo.TYPE_HDMI_EARC)))
        assertEquals(listOf("Dahili hoparlör"), anticipatedRouteLabels(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
    }

    @Test
    fun anticipatedRoutesRetainMixedOutputsWithoutPromotingHdmi() {
        val types = listOf(AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_USB_HEADSET, 9999)
        val labels = anticipatedRouteLabels(types)
        assertEquals(setOf("ARC", "Bluetooth", "USB", "Bilinmeyen tür (9999)"), labels?.toSet())
        assertEquals(labels, anticipatedRouteLabels(types.reversed()))
    }
}
