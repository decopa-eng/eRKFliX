package dev.jdtech.jellyfin.server.jellyfin

import android.app.Application
import android.hardware.display.DisplayManager
import android.view.Display
import dev.jdtech.jellyfin.domain.playback.port.snapshot
import dev.jdtech.jellyfin.player.DeviceCodecProbe
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #385: the About screen builds the report from the application context, which has no display.
 * `Context.display` throws for it from API 30 on, so the export failed every time.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class DeviceCapabilityReportDisplayTest {

    @Test
    fun `builds the report from the application context`() {
        val context = RuntimeEnvironment.getApplication()
        val codecs = DeviceCodecProbe(context)

        val report =
            DeviceCapabilityReportBuilder.build(
                context = context,
                decoders = codecs.snapshot(),
                profiles = JellyfinDeviceProfiles(),
                findroidVersion = "2.4.0",
                findroidBuildType = "debug",
                transcodeDolbyVision = false,
                directPlayDolbyVision = false,
            )

        assertTrue(report.display.widthPx > 0)
        assertTrue(report.display.heightPx > 0)
        assertTrue(report.display.refreshRateHz > 0f)
        assertTrue(report.display.supportedRefreshRatesHz.isNotEmpty())
    }

    @Test
    fun `the report carries the panel's resolution`() {
        // #1029: the export said 2161 high on a 1080x2400 phone, the app window without the
        // system bars. Robolectric draws the window as large as the panel, so this pins the
        // source of the numbers (the display mode, as About shows it) more than it shows the bug.
        val context = RuntimeEnvironment.getApplication()
        val display =
            context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

        val report =
            DeviceCapabilityReportBuilder.build(
                context = context,
                decoders = DeviceCodecProbe(context).snapshot(),
                profiles = JellyfinDeviceProfiles(),
                findroidVersion = "2.4.0",
                findroidBuildType = "debug",
                transcodeDolbyVision = false,
                directPlayDolbyVision = false,
            )

        assertEquals(display.mode.physicalWidth, report.display.widthPx)
        assertEquals(display.mode.physicalHeight, report.display.heightPx)
    }
}
