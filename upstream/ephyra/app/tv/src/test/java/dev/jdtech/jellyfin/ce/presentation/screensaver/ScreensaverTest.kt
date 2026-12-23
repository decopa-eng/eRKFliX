package dev.jdtech.jellyfin.ce.presentation.screensaver

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ScreensaverTest {

    private lateinit var context: Context
    private lateinit var appPreferences: AppPreferences

    @BeforeEach
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val sp = context.getSharedPreferences("test_screensaver_prefs", Context.MODE_PRIVATE)
        appPreferences = AppPreferences(sp)
    }

    @Test
    fun `screensaver preferences have expected defaults`() {
        assertEquals("random", appPreferences.getValue(appPreferences.tvScreensaverSource))
        assertEquals("20", appPreferences.getValue(appPreferences.tvScreensaverInterval))
        assertTrue(appPreferences.getValue(appPreferences.tvScreensaverShowClock))
    }

    @Test
    fun `screensaver preferences update correctly`() {
        appPreferences.setValue(appPreferences.tvScreensaverSource, "recently_added")
        assertEquals("recently_added", appPreferences.getValue(appPreferences.tvScreensaverSource))

        appPreferences.setValue(appPreferences.tvScreensaverInterval, "30")
        assertEquals("30", appPreferences.getValue(appPreferences.tvScreensaverInterval))

        appPreferences.setValue(appPreferences.tvScreensaverShowClock, false)
        assertFalse(appPreferences.getValue(appPreferences.tvScreensaverShowClock))
    }
}
