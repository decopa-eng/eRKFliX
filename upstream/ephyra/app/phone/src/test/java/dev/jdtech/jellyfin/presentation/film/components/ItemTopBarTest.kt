package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/** #437: the top bar darkens what is under it only when that is artwork. */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ItemTopBarTest {
    @Test
    fun `over artwork the bar has its dark scrim`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(overArtwork = true)

            assertNotEquals(Color.White, topLeftPixel())
        }

    @Test
    fun `without artwork the bar leaves the page as it is`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(overArtwork = false)

            assertEquals(Color.White, topLeftPixel())
        }

    private fun AndroidComposeUiTest<ComponentActivity>.topLeftPixel(): Color =
        onNodeWithTag("page").captureToImage().toPixelMap()[0, 0]

    private fun AndroidComposeUiTest<ComponentActivity>.show(overArtwork: Boolean) {
        setContent {
            FindroidTheme {
                Box(modifier = Modifier.background(Color.White).testTag("page")) {
                    ItemTopBar(
                        hasBackButton = true,
                        hasHomeButton = false,
                        overArtwork = overArtwork,
                    )
                }
            }
        }
    }
}
