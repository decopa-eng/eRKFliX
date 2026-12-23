package dev.jdtech.jellyfin.player.local.engine.mpv

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * #1073: on the Pixel 11 family mpv decodes with `mediacodec-copy` where the setting says
 * `mediacodec`; every other device and every other mode is left alone.
 */
class MpvDeviceRulesTest {

    private val pixel11Models =
        listOf("Pixel 11", "Pixel 11 Pro", "Pixel 11 Pro XL", "Pixel 11 Pro Fold")

    @Test
    fun `every Pixel 11 model gets copy decoding for mediacodec`() {
        for (model in pixel11Models) {
            assertEquals(
                "mediacodec-copy",
                MpvDeviceRules.hwdec("mediacodec", manufacturer = "Google", model = model),
                model,
            )
        }
    }

    @Test
    fun `the rule lists the four Pixel 11 models and no other`() {
        assertEquals(pixel11Models.toSet(), MpvDeviceRules.PIXEL_11_COPY_DECODING.models)
    }

    @Test
    fun `other modes are kept on a Pixel 11`() {
        for (hwdec in listOf("no", "mediacodec-copy", "auto", "auto-copy", "")) {
            assertEquals(
                hwdec,
                MpvDeviceRules.hwdec(hwdec, manufacturer = "Google", model = "Pixel 11 Pro"),
            )
        }
    }

    @Test
    fun `another Google model keeps mediacodec`() {
        for (model in
            listOf("Pixel 10", "Pixel 10 Pro", "Pixel 11a", "Pixel 1", "Pixel Tablet", "")) {
            assertEquals(
                "mediacodec",
                MpvDeviceRules.hwdec("mediacodec", manufacturer = "Google", model = model),
                model,
            )
        }
    }

    @Test
    fun `another manufacturer with the same model string keeps mediacodec`() {
        for (manufacturer in listOf("samsung", "Xiaomi", "Googlee", "")) {
            assertEquals(
                "mediacodec",
                MpvDeviceRules.hwdec("mediacodec", manufacturer = manufacturer, model = "Pixel 11"),
                manufacturer,
            )
        }
    }

    @Test
    fun `case and surrounding whitespace do not hide a Pixel 11`() {
        assertEquals(
            "mediacodec-copy",
            MpvDeviceRules.hwdec("mediacodec", "google", "pixel 11 pro"),
        )
        assertEquals("mediacodec-copy", MpvDeviceRules.hwdec("mediacodec", "GOOGLE", "PIXEL 11"))
        assertEquals(
            "mediacodec-copy",
            MpvDeviceRules.hwdec("mediacodec", " Google ", " Pixel 11 Pro Fold\n"),
        )
        assertEquals("mediacodec-copy", MpvDeviceRules.hwdec("MediaCodec", "Google", "Pixel 11"))
    }

    @Test
    fun `a mode that is kept comes back exactly as given`() {
        assertEquals(" MediaCodec ", MpvDeviceRules.hwdec(" MediaCodec ", "Google", "Pixel 10"))
        assertEquals("NO", MpvDeviceRules.hwdec("NO", "Google", "Pixel 11"))
    }
}
