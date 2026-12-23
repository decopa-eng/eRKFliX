package dev.jdtech.jellyfin.ce.ui.components

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.jdtech.jellyfin.domain.catalog.model.SortBy
import dev.jdtech.jellyfin.domain.catalog.model.SortOrder
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** The CE sort dialog (#418): one focus stop per option, and OK selects. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp")
class TvSortByDialogTest {
    private val updates = mutableListOf<Pair<SortBy, SortOrder>>()

    private fun ComposeUiTest.setUp() {
        setContent {
            FindroidTheme {
                TvSortByDialog(
                    currentSortBy = SortBy.NAME,
                    currentSortOrder = SortOrder.ASCENDING,
                    onUpdate = { sortBy, sortOrder -> updates += sortBy to sortOrder },
                    onDismissRequest = {},
                )
            }
        }
        waitForIdle()
    }

    private fun focusableInside(tag: String): SemanticsMatcher =
        hasAnyAncestor(hasTestTag(tag)) and isFocusable()

    @Test
    fun eachOptionIsOneFocusStop() = runComposeUiTest {
        setUp()
        // The radio button inside a row is not a focus stop of its own.
        onAllNodes(focusableInside(sortOptionTag(SortBy.NAME)), useUnmergedTree = true)
            .assertCountEquals(0)

        onNodeWithTag(sortOptionTag(SortBy.NAME)).requestFocus()
        onNodeWithTag(sortOptionTag(SortBy.NAME)).performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
        onNodeWithTag(sortOptionTag(SortBy.IMDB_RATING)).assertIsFocused()
    }

    @Test
    fun okSelectsTheOptionAndTheOrder() = runComposeUiTest {
        setUp()
        onNodeWithTag(sortOptionTag(SortBy.DATE_ADDED)).requestFocus()
        onNodeWithTag(sortOptionTag(SortBy.DATE_ADDED)).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        waitForIdle()

        onNodeWithTag(sortOrderTag(SortOrder.DESCENDING)).requestFocus()
        onNodeWithTag(sortOrderTag(SortOrder.DESCENDING)).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        waitForIdle()

        assertEquals(
            listOf(
                SortBy.DATE_ADDED to SortOrder.ASCENDING,
                SortBy.DATE_ADDED to SortOrder.DESCENDING,
            ),
            updates,
        )
    }
}
