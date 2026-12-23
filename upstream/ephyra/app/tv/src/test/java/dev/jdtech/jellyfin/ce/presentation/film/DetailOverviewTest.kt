package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotFocusable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import dev.jdtech.jellyfin.ce.ui.components.TV_OVERVIEW_TAG
import dev.jdtech.jellyfin.ce.ui.components.TV_TEXT_DIALOG_TAG
import dev.jdtech.jellyfin.ce.ui.components.TV_TEXT_DIALOG_TEXT_TAG
import dev.jdtech.jellyfin.ce.ui.personCardTag
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.core.presentation.dummy.dummyPerson
import dev.jdtech.jellyfin.core.presentation.dummy.dummySeason
import dev.jdtech.jellyfin.core.presentation.dummy.dummyShow
import dev.jdtech.jellyfin.domain.catalog.model.Movie
import dev.jdtech.jellyfin.domain.common.model.asString
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.episode.EpisodeState
import dev.jdtech.jellyfin.film.presentation.movie.MovieState
import dev.jdtech.jellyfin.film.presentation.season.SeasonState
import dev.jdtech.jellyfin.film.presentation.show.ShowState
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension
import org.robolectric.shadows.ShadowDialog

/**
 * A long overview on the TV movie, show and season pages is cut, takes focus between the page's top
 * and its buttons, and opens in full on OK (#545). A short one takes no focus.
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class DetailOverviewTest {
    private val actors =
        (0 until 6).map {
            dummyPerson.copy(id = UUID(2, it.toLong()).toString().toItemId(), name = "Actor $it")
        }

    private val longOverview = "A long overview that wraps over several lines. ".repeat(20)

    private val longMovie =
        dummyMovie.copy(
            name = "Long Movie",
            trailer = null,
            playbackPositionTicks = 0,
            played = false,
            favorite = false,
            overview = longOverview,
        )

    private val overview = hasTestTag(TV_OVERVIEW_TAG)

    /** Like the Android TV default; Robolectric isn't a TV (see [DetailDownToRowTest]). */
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

    /** OK opens the full text titled [title]; Back closes it and focus returns to the overview. */
    private fun ComposeUiTest.assertOpensInFull(title: String, text: String) {
        press(Key.DirectionCenter)
        onNodeWithTag(TV_TEXT_DIALOG_TEXT_TAG).assertIsFocused().assert(hasText(text))
        onNodeWithTag(TV_TEXT_DIALOG_TAG).assert(hasAnyDescendant(hasText(title)))

        // Back on the remote, as the dialog's window gets it.
        runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        waitForIdle()

        onNodeWithTag(TV_TEXT_DIALOG_TEXT_TAG).assertDoesNotExist()
        onNode(overview).assertIsFocused()
    }

    private fun ComposeUiTest.assertOnScreen(text: String) {
        val bounds = onNodeWithText(text).getUnclippedBoundsInRoot()
        assertTrue(bounds.top >= 0.dp, message = "$text is above the screen: $bounds")
    }

    /** Focus is on one of the cast cards. */
    private val castFocused: SemanticsMatcher =
        actors
            .map { isFocused() and hasParent(hasTestTag(personCardTag(it.id))) }
            .reduce { a, b -> a or b }

    @Test
    fun `Up from Play focuses a cut movie overview, which opens in full`() = runComposeUiTest {
        setMovie(longMovie)
        onNodeWithText("Play").assertIsFocused()

        press(Key.DirectionUp)

        onNode(overview).assertIsFocused()
        assertOnScreen(longMovie.name)
        assertOpensInFull(longMovie.name, longOverview)
    }

    @Test
    fun `Down from the overview returns to the button that was left, then reaches the cast`() =
        runComposeUiTest {
            setMovie(longMovie)

            press(Key.DirectionRight)
            onNodeWithText("Mark as played").assertIsFocused()
            press(Key.DirectionUp)
            onNode(overview).assertIsFocused()
            press(Key.DirectionDown)
            onNodeWithText("Mark as played").assertIsFocused()

            press(Key.DirectionDown)
            onNode(castFocused).assertExists()
            press(Key.DirectionUp)
            onNodeWithText("Mark as played").assertIsFocused()
            assertOnScreen(longMovie.name)
        }

    /** Pixels in the ring's colour around the overview, on the page's window (not the dialog's). */
    private fun ComposeUiTest.ringPixelsAroundOverview(primary: Color): Int {
        val box = onNode(overview).getBoundsInRoot()
        val area =
            Rect(box.left.value, box.top.value, box.right.value, box.bottom.value).inflate(8f)
        val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
        var found = 0
        for (x in
            area.left.roundToInt().coerceAtLeast(0) until
                area.right.roundToInt().coerceAtMost(pixels.width)) {
            for (y in
                area.top.roundToInt().coerceAtLeast(0) until
                    area.bottom.roundToInt().coerceAtMost(pixels.height)) {
                val c = pixels[x, y]
                if (
                    abs(c.red - primary.red) < 0.08f &&
                        abs(c.green - primary.green) < 0.08f &&
                        abs(c.blue - primary.blue) < 0.08f
                ) {
                    found++
                }
            }
        }
        return found
    }

    @Test
    fun `the page's overview shows no ring while its dialog is open`() = runComposeUiTest {
        var primary = Color.Unspecified
        setTvContent {
            primary = MaterialTheme.colorScheme.primary
            MovieScreenLayout(state = MovieState(movie = longMovie, actors = actors), onAction = {})
        }
        press(Key.DirectionUp)
        onNode(overview).assertIsFocused()
        val focused = ringPixelsAroundOverview(primary)
        assertTrue(focused > 100, message = "$focused ring pixels around the focused overview")

        press(Key.DirectionCenter)
        onNodeWithTag(TV_TEXT_DIALOG_TEXT_TAG).assertIsFocused()
        assertEquals(0, ringPixelsAroundOverview(primary))

        runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        waitForIdle()
        onNode(overview).assertIsFocused()
        assertTrue(ringPixelsAroundOverview(primary) > 100)
    }

    @Test
    fun `a movie overview that fits takes no focus`() = runComposeUiTest {
        setMovie(longMovie.copy(overview = "Short."))
        onNode(overview).assert(isNotFocusable())

        press(Key.DirectionUp)

        onNodeWithText("Play").assertIsFocused()
    }

    @Test
    fun `Up from Play focuses a cut show overview, which opens in full`() = runComposeUiTest {
        val show = dummyShow.copy(name = "Long Show", overview = longOverview)
        setTvContent {
            ShowScreenLayout(
                state = ShowState(show = show, seasons = listOf(dummySeason), actors = actors),
                onAction = {},
            )
        }
        onNodeWithText("Play").assertIsFocused()

        press(Key.DirectionUp)

        onNode(overview).assertIsFocused()
        assertOnScreen(show.name)
        assertOpensInFull(show.name, longOverview)
    }

    private val seasons =
        (1..2).map {
            dummySeason.copy(id = UUID(4, it.toLong()).toString().toItemId(), name = "Season $it")
        }

    private val longEpisode =
        dummyEpisode.copy(
            id = UUID(5, 1).toString().toItemId(),
            name = "Long Episode",
            indexNumber = 1,
            overview = longOverview,
            played = false,
            playbackPositionTicks = 0,
        )
    private val shortEpisode =
        longEpisode.copy(
            id = UUID(5, 2).toString().toItemId(),
            name = "Short Episode",
            indexNumber = 2,
            overview = "Short.",
        )

    private fun ComposeUiTest.setSeason() = setTvContent {
        val state =
            SeasonState(
                season = seasons[0],
                seriesSeasons = seasons,
                episodes = listOf(longEpisode, shortEpisode),
                isLoading = false,
            )
        SeasonScreenLayout(
            state = state,
            loadError = null,
            onRetry = {},
            episodes = state.episodes,
            selection = EpisodeSelection(longEpisode.id.asString()),
            episodeState = { EpisodeState() },
            onSelectSeason = {},
            onPlay = { _, _, _ -> },
            onAction = {},
        )
    }

    private fun episodeCard(name: String): SemanticsMatcher =
        isFocused() and hasParent(hasAnyDescendant(hasText(name, substring = true)))

    @Test
    fun `on the season page a cut episode overview sits between the buttons and the seasons`() =
        runComposeUiTest {
            setSeason()
            onNode(episodeCard(longEpisode.name)).assertExists()

            press(Key.DirectionUp)
            onNodeWithText("Play").assertIsFocused()
            press(Key.DirectionUp)
            onNode(overview).assertIsFocused()
            press(Key.DirectionUp)
            onNodeWithText("Season 1").assertIsFocused()

            press(Key.DirectionDown)
            onNode(overview).assertIsFocused()
            assertOpensInFull(longEpisode.name, longOverview)
            press(Key.DirectionDown)
            onNodeWithText("Play").assertIsFocused()
        }

    @Test
    fun `moving between episodes changes whether the overview takes focus, not the focus`() =
        runComposeUiTest {
            setSeason()
            onNode(overview).assert(isFocusable())

            press(Key.DirectionRight)
            onNode(episodeCard(shortEpisode.name)).assertExists()
            onNode(overview).assert(isNotFocusable()).assert(hasAnyDescendant(hasText("Short.")))

            press(Key.DirectionLeft)
            onNode(episodeCard(longEpisode.name)).assertExists()
            onNode(overview).assert(isFocusable())
        }
}
