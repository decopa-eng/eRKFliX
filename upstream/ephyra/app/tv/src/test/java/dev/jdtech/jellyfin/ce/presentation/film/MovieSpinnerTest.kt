package dev.jdtech.jellyfin.ce.presentation.film

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.jdtech.jellyfin.core.presentation.dummy.dummyMovie
import dev.jdtech.jellyfin.film.presentation.movie.MovieState
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** The TV movie page drops its spinner once the movie has loaded (#544). */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-television")
class MovieSpinnerTest {
    private fun ComposeUiTest.spinners(state: MovieState): Int {
        setContent { FindroidTheme { MovieScreenLayout(state = state, onAction = {}) } }
        waitForIdle()
        return onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes()
            .size
    }

    @Test
    fun `a loaded movie shows no spinner`() = runComposeUiTest {
        assertEquals(0, spinners(MovieState(movie = dummyMovie)))
    }

    @Test
    fun `a movie still loading shows the spinner`() = runComposeUiTest {
        assertEquals(1, spinners(MovieState()))
    }
}
