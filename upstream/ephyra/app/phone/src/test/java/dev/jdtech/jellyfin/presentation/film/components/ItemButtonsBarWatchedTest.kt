package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #397: the watched button is a toggle, on when the item is watched. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class ItemButtonsBarWatchedTest {
    private var clicks = 0

    @Test
    fun `a watched item has the button on`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(played = true)

            watchedButton().assertIsOn()
        }

    @Test
    fun `an unwatched item has the button off`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(played = false)

            watchedButton().assertIsOff()
        }

    @Test
    fun `tapping the button asks to change the watched state`() =
        runAndroidComposeUiTest<ComponentActivity> {
            show(played = false)

            watchedButton().performClick()

            assertEquals(1, clicks)
        }

    private fun AndroidComposeUiTest<ComponentActivity>.watchedButton() =
        onNodeWithContentDescription(activity!!.getString(CoreR.string.check_button_description))

    private fun AndroidComposeUiTest<ComponentActivity>.show(played: Boolean) {
        setContent {
            FindroidTheme {
                ItemButtonsBar(
                    item = dummyEpisode.copy(played = played),
                    onPlayClick = {},
                    onMarkAsPlayedClick = { clicks++ },
                    onMarkAsFavoriteClick = {},
                    onDownloadClick = {},
                    onDownloadCancelClick = {},
                    onDownloadDeleteClick = {},
                    onTrailerClick = {},
                )
            }
        }
    }
}
