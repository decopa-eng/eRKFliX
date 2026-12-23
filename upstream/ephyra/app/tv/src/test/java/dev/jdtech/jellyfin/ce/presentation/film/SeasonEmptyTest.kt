package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.jdtech.jellyfin.core.presentation.dummy.dummySeason
import dev.jdtech.jellyfin.domain.catalog.model.Season
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.film.presentation.episode.EpisodeState
import dev.jdtech.jellyfin.film.presentation.season.SeasonState
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import java.util.UUID
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** A TV season without episodes says so instead of a spinner, and its chip takes focus (#505). */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class SeasonEmptyTest {
    private val seasons: List<Season> =
        (1..3).map {
            dummySeason.copy(id = UUID(4, it.toLong()).toString().toItemId(), name = "Season $it")
        }

    private fun ComposeUiTest.setSeason(state: SeasonState) {
        setContent {
            FindroidTheme {
                SeasonScreenLayout(
                    state = state,
                    loadError = state.error,
                    onRetry = {},
                    episodes = state.episodes,
                    selection = EpisodeSelection(null),
                    episodeState = { EpisodeState() },
                    onSelectSeason = {},
                    onPlay = { _, _, _ -> },
                    onAction = {},
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.spinnerCount(): Int =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes()
            .size

    @Test
    fun `a loaded season without episodes says so and focuses its chip`() = runComposeUiTest {
        setSeason(SeasonState(season = seasons[2], seriesSeasons = seasons, isLoading = false))

        onNodeWithTag(SEASON_EMPTY_TAG).assertExists()
        onNodeWithText("Nothing here yet").assertExists()
        assertEquals(0, spinnerCount())
        onNode(isFocused()).assertExists()
        onNodeWithText("Season 3").assertIsFocused()
    }

    @Test
    fun `a season still loading shows the spinner`() = runComposeUiTest {
        setSeason(SeasonState(season = seasons[2], seriesSeasons = seasons, isLoading = true))

        onNodeWithTag(SEASON_EMPTY_TAG).assertDoesNotExist()
        assertEquals(1, spinnerCount())
    }
}
