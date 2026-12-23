package dev.jdtech.jellyfin.ce.presentation.screensaver

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** The screensaver settings put each value at the right of its row, apart from its label (#422). */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1920dp-h1080dp")
class ScreensaverSettingsScreenTest {
    @Test
    fun theValueStandsApartFromItsLabel() = runComposeUiTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appPreferences =
            AppPreferences(context.getSharedPreferences("screensaver_test", Context.MODE_PRIVATE))
        setContent {
            FindroidTheme {
                ScreensaverSettingsScreen(appPreferences = appPreferences, onBack = {})
            }
        }
        waitForIdle()

        listOf("Artwork source" to "Random", "Switch interval" to "20 seconds").forEach {
            (label, value) ->
            // On a row about 1300 dp wide, the value sits at the far end, not right after the
            // label.
            val gap = bounds(value).left - bounds(label).right
            assertTrue(gap > 400.dp, message = "$label: gap between label and value is $gap")
        }
    }

    private fun ComposeUiTest.bounds(text: String) =
        onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
}
