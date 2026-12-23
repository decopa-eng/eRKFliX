package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.core.presentation.ephyra.EphyraMotion
import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.models.HomeSection
import dev.jdtech.jellyfin.models.UiText
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #393: an item that lands at the front of a Home row (something just watched joins Continue
 * Watching) sat half off the left edge, because the row kept its old first card in place.
 *
 * #640: the cards animate into their new places instead of snapping there.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h914dp")
class HomeSectionStartTest {
    private fun movie(name: String): Movie =
        dummyMovie.copy(id = UUID.randomUUID().toString().toItemId(), name = name)

    private val sectionId = UUID.randomUUID().toString().toItemId()
    private var items by mutableStateOf(listOf<Item>())

    private fun section() = HomeSection(sectionId, UiText.DynamicString("Row"), items)

    private fun AndroidComposeUiTest<ComponentActivity>.setRow(initial: List<Item>) {
        items = initial
        setContent {
            FindroidTheme {
                HomeSection(
                    section = section(),
                    itemsPadding = PaddingValues(horizontal = 24.dp),
                    onAction = {},
                )
            }
        }
        waitForIdle()
    }

    /** The row as Home shows it: an item of Home's own list, which animates its items too. */
    private fun AndroidComposeUiTest<ComponentActivity>.setRowInHome(initial: List<Item>) {
        items = initial
        setContent {
            FindroidTheme {
                LazyColumn {
                    items(listOf(section()), key = { it.id }) { section ->
                        HomeSection(
                            section = section,
                            itemsPadding = PaddingValues(horizontal = 24.dp),
                            onAction = {},
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.leftOf(text: String): Float =
        onNodeWithText(text).fetchSemanticsNode().positionInRoot.x

    @Test
    fun aNewFirstItemShowsAtTheStart() =
        runAndroidComposeUiTest<ComponentActivity> {
            val old = movie("Old movie")
            setRow(listOf(old))
            onNodeWithText("Old movie").assertLeftPositionInRootIsEqualTo(24.dp)

            items = listOf(movie("New movie"), old)
            waitForIdle()

            onNodeWithText("New movie").assertLeftPositionInRootIsEqualTo(24.dp)
        }

    @Test
    fun anItemAlreadyInTheRowThatMovesToTheFrontShowsAtTheStart() =
        runAndroidComposeUiTest<ComponentActivity> {
            val a = movie("Movie A")
            val b = movie("Movie B")
            val c = movie("Movie C")
            setRowInHome(listOf(a, b, c))
            onNodeWithText("Movie A").assertLeftPositionInRootIsEqualTo(24.dp)

            // Watched further elsewhere: the same item, with new progress, now first.
            items = listOf(b.copy(name = "Movie B", playbackPositionTicks = 1), a, c)
            waitForIdle()

            onNodeWithText("Movie B").assertLeftPositionInRootIsEqualTo(24.dp)
        }

    @Test
    fun aNewFirstItemShowsAtTheStartOfARowInHome() =
        runAndroidComposeUiTest<ComponentActivity> {
            val old = movie("Old movie")
            setRowInHome(listOf(old))

            items = listOf(movie("New movie"), old)
            waitForIdle()

            onNodeWithText("New movie").assertLeftPositionInRootIsEqualTo(24.dp)
        }

    @Test
    fun theCardsSlideToTheirNewPlaces() =
        runAndroidComposeUiTest<ComponentActivity> {
            val a = movie("Movie A")
            val b = movie("Movie B")
            setRow(listOf(a, b))
            val start = leftOf("Movie A")
            val next = leftOf("Movie B")

            mainClock.autoAdvance = false
            items = listOf(movie("New movie"), a, b)
            // Frame by frame: the change lands a few frames in, then the slide runs its course.
            val frames = EphyraMotion.DURATION_MEDIUM / 2 / 16 + 3
            repeat(frames) {
                mainClock.advanceTimeByFrame()
                waitForIdle()
            }
            val halfway = leftOf("Movie A")
            mainClock.autoAdvance = true
            waitForIdle()

            // Halfway through, the old first card is on its way to the second place, not there yet.
            assertTrue(halfway > start, message = "$halfway should be past $start")
            assertTrue(halfway < next, message = "$halfway should be short of $next")
            assertEquals(next, leftOf("Movie A"), absoluteTolerance = 1f)
            onNodeWithText("New movie").assertLeftPositionInRootIsEqualTo(24.dp)
        }

    @Test
    fun aRowTheUserScrolledStaysWhereItIs() =
        runAndroidComposeUiTest<ComponentActivity> {
            val old = (1..6).map { movie("Movie $it") }
            setRow(old)
            onNodeWithText("Movie 1").performTouchInput { swipeLeft() }
            waitForIdle()
            val shown = leftOf("Movie 3")

            items = listOf(movie("New movie")) + old
            waitForIdle()

            // The cards the user scrolled to stay put; the new one is off to the left, out of view.
            assertNotEquals(0f, shown)
            assertEquals(shown, leftOf("Movie 3"), absoluteTolerance = 1f)
        }
}
