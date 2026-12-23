package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.ce.ui.personCardTag
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.core.presentation.dummy.dummyPerson
import dev.jdtech.jellyfin.core.presentation.dummy.dummySeason
import dev.jdtech.jellyfin.core.presentation.dummy.dummyShow
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.movie.MovieState
import dev.jdtech.jellyfin.film.presentation.show.ShowState
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Down from the buttons of the TV movie and show pages reaches the next row, also while that row is
 * below the screen, and moving along the buttons keeps the title on screen (#514).
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class DetailDownToRowTest {
    private val actors =
        (0 until 6).map {
            dummyPerson.copy(id = UUID(2, it.toLong()).toString().toItemId(), name = "Actor $it")
        }

    private val longOverview = "A long overview that wraps over several lines. ".repeat(20)
    private val studios = (0 until 30).map { "Studio with a long name $it" }

    private val tallMovie =
        dummyMovie.copy(
            trailer = null,
            playbackPositionTicks = 0,
            played = false,
            favorite = false,
            tagline = "A tagline",
            overview = longOverview,
            genres = listOf("Comedy", "Romance", "Crime"),
            studios = studios,
        )

    private val shortMovie =
        tallMovie.copy(
            tagline = null,
            overview = "Short.",
            genres = emptyList(),
            studios = emptyList(),
        )

    /**
     * Like the Android TV default, it scrolls a focused child to a third of the list. Robolectric
     * isn't a TV, so the test provides it.
     */
    @OptIn(ExperimentalFoundationApi::class)
    private val tvPivot =
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float,
            ): Float = offset - containerSize * 0.3f
        }

    @OptIn(ExperimentalFoundationApi::class)
    private fun ComposeUiTest.setTvContent(content: @Composable () -> Unit) {
        setContent {
            CompositionLocalProvider(LocalBringIntoViewSpec provides tvPivot) {
                FindroidTheme { content() }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.setMovie(movie: Movie) = setTvContent {
        MovieScreenLayout(state = MovieState(movie = movie, actors = actors), onAction = {})
    }

    private fun ComposeUiTest.press(key: Key) {
        onNode(isFocused()).performKeyInput { pressKey(key) }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
    }

    private fun ComposeUiTest.assertCastCardFocused(index: Int) {
        onNode(isFocused() and hasParent(hasTestTag(personCardTag(actors[index].id))))
            .assertExists()
    }

    private fun ComposeUiTest.assertOnScreen(text: String) {
        val bounds = onNodeWithText(text).getUnclippedBoundsInRoot()
        assertTrue(bounds.top >= 0.dp, message = "$text is above the screen: $bounds")
    }

    @Test
    fun `Down from Play focuses the first cast card while the row is below the screen`() =
        runComposeUiTest {
            setMovie(tallMovie)
            onNodeWithText("Play").assertIsFocused()

            press(Key.DirectionDown)

            assertCastCardFocused(0)
        }

    @Test
    fun `Down from Play focuses the first cast card while the row is on screen`() =
        runComposeUiTest {
            setMovie(shortMovie)

            press(Key.DirectionDown)

            assertCastCardFocused(0)
        }

    @Test
    fun `moving along the buttons keeps the title on screen`() = runComposeUiTest {
        setMovie(tallMovie)

        press(Key.DirectionRight)
        onNodeWithText("Mark as played").assertIsFocused()
        press(Key.DirectionRight)
        onNodeWithText("Add to favorites").assertIsFocused()

        assertOnScreen(tallMovie.name)
    }

    @Test
    fun `Up from the cast returns to the button that was left and scrolls back to the top`() =
        runComposeUiTest {
            setMovie(tallMovie)

            press(Key.DirectionRight)
            press(Key.DirectionDown)
            assertCastCardFocused(0)
            press(Key.DirectionUp)

            onNodeWithText("Mark as played").assertIsFocused()
            assertOnScreen(tallMovie.name)
        }

    @Test
    fun `Down from Play on the show page focuses the first season while it is below the screen`() =
        runComposeUiTest {
            val seasons =
                (0 until 3).map {
                    dummySeason.copy(
                        id = UUID(3, it.toLong()).toString().toItemId(),
                        name = "Season card $it",
                    )
                }
            setTvContent {
                ShowScreenLayout(
                    state =
                        ShowState(
                            show =
                                dummyShow.copy(
                                    overview = longOverview,
                                    genres = listOf("Comedy", "Romance", "Crime"),
                                    studios = studios,
                                ),
                            seasons = seasons,
                            actors = actors,
                            director = actors[0],
                            writers = actors,
                        ),
                    onAction = {},
                )
            }
            onNodeWithText("Play").assertIsFocused()

            press(Key.DirectionDown)

            onNode(isFocused() and hasParent(hasAnyDescendant(hasText("Season card 0"))))
                .assertExists()
        }
}
