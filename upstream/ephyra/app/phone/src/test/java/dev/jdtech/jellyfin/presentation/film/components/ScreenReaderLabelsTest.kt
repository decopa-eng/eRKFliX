package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.core.presentation.dummy.dummyShow
import dev.jdtech.jellyfin.core.presentation.dummy.dummyUser
import dev.jdtech.jellyfin.domain.catalog.model.CollectionType
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.models.HomeItem
import dev.jdtech.jellyfin.models.View
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #441: what a screen reader says for the Home buttons and the badges on a card. Every button has a
 * label, and the watched tick no longer says "Episode watched indicator" on a movie.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w411dp-h914dp")
class ScreenReaderLabelsTest {
    private fun AndroidComposeUiTest<ComponentActivity>.string(id: Int) = activity!!.getString(id)

    @Test
    fun `the Home header buttons say what they do`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    HomeHeader(
                        serverName = "Ephyra Test",
                        onServerClick = {},
                        onSearchClick = {},
                        onUserClick = {},
                        user = dummyUser,
                    )
                }
            }

            onNodeWithContentDescription("Search").assertHasClickAction()
            onNodeWithContentDescription("Profile").assertHasClickAction()
            // The avatar's initial is not read as the button's name.
            onAllNodesWithText(dummyUser.name.take(1).uppercase()).assertCountEquals(0)
        }

    @Test
    fun `the arrow of a Latest row says it opens the library`() =
        runAndroidComposeUiTest<ComponentActivity> {
            val view =
                View(
                    UUID.randomUUID().toString().toItemId(),
                    "Movies",
                    listOf(dummyMovie),
                    CollectionType.Movies,
                )
            setContent {
                FindroidTheme {
                    HomeView(
                        view = HomeItem.ViewItem(view),
                        itemsPadding = PaddingValues(),
                        onAction = {},
                    )
                }
            }

            onNodeWithContentDescription(string(CoreR.string.view_all)).assertHasClickAction()
        }

    @Test
    fun `a watched movie says Watched, not Episode watched indicator`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    ItemCard(
                        item = dummyMovie.copy(played = true),
                        direction = Direction.VERTICAL,
                        onClick = {},
                    )
                }
            }

            onAllNodesWithContentDescription("Watched").assertCountEquals(1)
            onAllNodesWithContentDescription("Episode watched indicator").assertCountEquals(0)
        }

    @Test
    fun `the unwatched count says what it counts`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    ItemCard(
                        item = dummyShow.copy(unplayedItemCount = 5),
                        direction = Direction.VERTICAL,
                        onClick = {},
                    )
                }
            }

            onAllNodesWithContentDescription("5 unwatched").assertCountEquals(1)
        }
}
