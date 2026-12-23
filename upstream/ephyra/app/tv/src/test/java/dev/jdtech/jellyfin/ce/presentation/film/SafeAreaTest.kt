package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import dev.jdtech.jellyfin.ce.ui.TvSafeArea
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.home.HomeState
import dev.jdtech.jellyfin.film.presentation.library.LibraryState
import dev.jdtech.jellyfin.models.HomeItem
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #423: text stays above the bottom of the TV safe area (5 %, 27 dp) on a 960 x 540 dp screen. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp")
class SafeAreaTest {
    private val safeBottom: Dp = 540.dp - TvSafeArea.vertical

    private val title = "The Great St. Louis Bank Robbery"
    private val movies =
        (0 until 6).map {
            dummyMovie.copy(id = UUID(0, it.toLong()).toString().toItemId(), name = "$title $it")
        }

    private fun assertAboveSafeBottom(bottom: Dp, what: String) {
        assertTrue(
            bottom <= safeBottom,
            message = "$what ends at $bottom, below the safe area ($safeBottom)",
        )
    }

    /**
     * Robolectric's text metrics are not the device's, so this checks the cause instead of pixels:
     * a Home card's title gets one line (two lines of a poster row end at 525 dp on a 1080p TV, one
     * line at 501 dp; at font scale 1.3, 534 and 507 dp).
     */
    @Test
    fun homeCardTitleIsOneLine() = runComposeUiTest {
        setContent {
            FindroidTheme {
                HomeScreenLayout(
                    state =
                        HomeState(
                            suggestionsSection =
                                HomeItem.Suggestions(
                                    id = UUID(1, 0).toString().toItemId(),
                                    items = movies,
                                ),
                            isLoading = false,
                        ),
                    refreshed = true,
                    onAction = {},
                )
            }
        }
        waitForIdle()
        val card = hasAnyAncestor(hasTestTag(homeCardTag(movies[0].id)))
        onNode(card and isFocusable()).assertIsFocused()

        // The poster without an image shows the name too: the title is the one below it.
        val title =
            onAllNodes(card and hasText("$title 0"), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .maxBy { it.boundsInRoot.bottom }
        val layouts = mutableListOf<TextLayoutResult>()
        title.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals(1, layouts.single().layoutInput.maxLines)
    }

    @Test
    fun libraryCounterStaysInTheSafeArea() = runComposeUiTest {
        setContent {
            FindroidTheme {
                LibraryScreenLayout(
                    libraryName = "Movies",
                    state = LibraryState(items = flowOf(PagingData.from(movies))),
                    onAction = {},
                )
            }
        }
        waitForIdle()
        val counter = onNodeWithText("1 / ${movies.size}")
        assertAboveSafeBottom(counter.getBoundsInRoot().bottom, "The position counter")
    }
}
