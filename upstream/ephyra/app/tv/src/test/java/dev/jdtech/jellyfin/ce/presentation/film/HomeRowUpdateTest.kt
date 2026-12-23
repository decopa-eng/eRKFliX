package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.ce.ui.TvSafeArea
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.home.HomeState
import dev.jdtech.jellyfin.models.HomeItem
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #688: a Home row that changes under the focused card. Focus follows the card and the row keeps it
 * on screen; a focused card that leaves hands focus to the one that takes its place.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp")
class HomeRowUpdateTest {
    private val movies: List<Item> =
        (0 until 10).map {
            dummyMovie.copy(id = UUID(0, it.toLong()).toString().toItemId(), name = "Movie $it")
        }

    private var items by mutableStateOf(movies)

    private fun ComposeUiTest.setUpHome() {
        setContent {
            FindroidTheme {
                HomeScreenLayout(
                    state =
                        HomeState(
                            suggestionsSection =
                                HomeItem.Suggestions(
                                    id = UUID(1, 0).toString().toItemId(),
                                    items = items,
                                ),
                            isLoading = false,
                        ),
                    refreshed = true,
                    onAction = {},
                )
            }
        }
        waitForIdle()
    }

    private fun card(item: Item): SemanticsMatcher =
        hasAnyAncestor(hasTestTag(homeCardTag(item.id))) and isFocusable()

    private fun ComposeUiTest.assertOnScreen(item: Item) {
        val bounds = onNode(card(item)).getBoundsInRoot()
        assertTrue(
            bounds.left >= TvSafeArea.horizontal,
            message = "${item.name} starts at ${bounds.left}",
        )
        assertTrue(bounds.right <= 960.dp, message = "${item.name} ends at ${bounds.right}")
    }

    @Test
    fun focusFollowsACardThatMovesToTheFront() = runComposeUiTest {
        setUpHome()
        val target = movies[4]
        onNode(card(target)).requestFocus()
        waitForIdle()

        items = listOf(target) + (movies - target)
        waitForIdle()

        onNode(card(target)).assertIsFocused()
        assertOnScreen(target)
    }

    @Test
    fun focusFollowsACardThatMovesToTheEnd() = runComposeUiTest {
        setUpHome()
        val target = movies[1]
        onNode(card(target)).requestFocus()
        waitForIdle()

        items = (movies - target) + target
        waitForIdle()

        onNode(card(target)).assertIsFocused()
        assertOnScreen(target)
    }

    @Test
    fun aFocusedCardThatLeavesHandsFocusToTheNext() = runComposeUiTest {
        setUpHome()
        val target = movies[2]
        onNode(card(target)).requestFocus()
        waitForIdle()

        items = movies - target
        waitForIdle()

        onNode(card(movies[3])).assertIsFocused()
        assertOnScreen(movies[3])
    }

    @Test
    fun aCardLandingInFrontOfTheFocusedFirstCardShows() = runComposeUiTest {
        setUpHome()
        onNode(card(movies[0])).assertIsFocused()
        val added = dummyMovie.copy(id = UUID(0, 99).toString().toItemId(), name = "Movie 99")

        items = listOf(added) + movies
        waitForIdle()

        onNode(card(movies[0])).assertIsFocused()
        assertOnScreen(added)
        assertOnScreen(movies[0])
    }
}
