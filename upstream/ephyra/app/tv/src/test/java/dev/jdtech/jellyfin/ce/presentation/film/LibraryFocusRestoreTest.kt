package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.library.LibraryAction
import dev.jdtech.jellyfin.film.presentation.library.LibraryState
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * "Open → Back → same card focused" for the CE library grid (#125, ADR 0003). A SaveableStateHolder
 * swaps the grid out and back in, the way Navigation 3 does for the entry below the top of the back
 * stack.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class LibraryFocusRestoreTest {
    private val movies: List<Item> =
        (0 until 40).map {
            dummyMovie.copy(id = UUID(0, it.toLong()).toString().toItemId(), name = "Movie $it")
        }

    private var detailOpen by mutableStateOf(false)
    private var opened: Item? = null

    private fun ComposeUiTest.setUpLibrary() {
        val items = flowOf(PagingData.from(movies))
        setContent {
            val stateHolder = rememberSaveableStateHolder()
            FindroidTheme {
                if (detailOpen) {
                    stateHolder.SaveableStateProvider("detail") { Box {} }
                } else {
                    stateHolder.SaveableStateProvider("library") {
                        LibraryScreenLayout(
                            libraryName = "Movies",
                            state = LibraryState(items = items),
                            onAction = { action ->
                                if (action is LibraryAction.OnItemClick) {
                                    opened = action.item
                                    detailOpen = true
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun card(item: Item): SemanticsMatcher =
        hasAnyAncestor(hasTestTag(libraryCardTag(item.id))) and isFocusable()

    @Test
    fun firstVisitFocusesTheFirstCard() = runComposeUiTest {
        setUpLibrary()
        waitForIdle()
        onNode(card(movies[0])).assertIsFocused()
    }

    @Test
    fun backFocusesTheCardThatWasOpened() = runComposeUiTest {
        setUpLibrary()
        val target = movies[27]

        // Scroll a few rows down (header is grid item 0) and focus a card there.
        onNode(hasScrollToIndexAction()).performScrollToIndex(1 + 27)
        onNode(card(target)).requestFocus()
        onNode(card(target)).assertIsFocused()

        detailOpen = true
        waitForIdle()
        detailOpen = false
        waitForIdle()

        onNode(card(target)).assertIsFocused()
    }
}
