package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.core.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(UnstableApi::class)
class LocalVideoDiagnosticsTest {
    @Test
    fun knownFormatMetadataIsPreservedWithoutInferringOutput() {
        val info = localVideoTrackInfo(Format.Builder()
            .setSampleMimeType("video/hevc")
            .setCodecs("hvc1")
            .setWidth(3840)
            .setHeight(2160)
            .setFrameRate(23.976f)
            .setAverageBitrate(45_000_000)
            .build())
        assertEquals(LocalVideoTrackInfo("video/hevc", "hvc1", 3840, 2160, 23.976f, 45_000_000, null), info)
    }

    @Test
    fun unknownMetadataStaysUnknown() {
        val info = localVideoTrackInfo(Format.Builder().build())
        assertNull(info.mime)
        assertNull(info.frameRate)
        assertNull(info.averageBitrate)
        assertNull(info.transfer)
        assertEquals(R.string.erk_audio_unknown, localVideoTransferLabel(null))
    }

    @Test
    fun transferLabelsDoNotInferHdrBrandOrDisplayMode() {
        assertEquals(R.string.erk_video_transfer_pq, localVideoTransferLabel(C.COLOR_TRANSFER_ST2084))
        assertEquals(R.string.erk_video_transfer_hlg, localVideoTransferLabel(C.COLOR_TRANSFER_HLG))
        assertEquals(R.string.erk_video_transfer_sdr, localVideoTransferLabel(C.COLOR_TRANSFER_SDR))
    }

    @Test
    fun displayModeDoesNotConfuseInvalidValuesWithReportedResolution() {
        assertEquals("1920 × 1080 · 23.976 Hz", displayModeDescription(1920, 1080, 23.976f))
        assertEquals("3840 × 2160 · 60.0 Hz", displayModeDescription(3840, 2160, 60f))
        assertNull(displayModeDescription(0, 1080, 60f))
        assertNull(displayModeDescription(1920, 1080, Float.NaN))
        assertNull(displayModeDescription(1920, 1080, 0f))
    }

    @Test
    fun hdrTypesAreDeduplicatedWithoutInferringActiveHdr() {
        assertEquals(emptyList<String>(), displayHdrLabels(intArrayOf()))
        assertEquals(listOf("Dolby Vision", "HDR10", "HLG", "HDR10+", "#99"),
            displayHdrLabels(intArrayOf(4, 2, 3, 1, 2, 99)))
    }
}
