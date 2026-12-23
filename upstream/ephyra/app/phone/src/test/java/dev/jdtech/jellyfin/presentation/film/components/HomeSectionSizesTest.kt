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
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #640 at the five window sizes of docs/tablet/6-test-matrix.md (card widths follow the width
 * class): a card already in a Home row that moves to the front shows at the start of the row, and
 * the cards slide to their new places instead of jumping.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class HomeSectionSizesTest {
    private fun movie(name: String): Movie =
        dummyMovie.copy(id = UUID.randomUUID().toString().toItemId(), name = name)

    private val sectionId = UUID.randomUUID().toString().toItemId()
    private var items by mutableStateOf(listOf<Item>())

    private fun AndroidComposeUiTest<ComponentActivity>.leftOf(text: String): Float =
        onNodeWithText(text).fetchSemanticsNode().positionInRoot.x

    private fun AndroidComposeUiTest<ComponentActivity>.check() {
        val a = movie("Movie A")
        val b = movie("Movie B")
        val c = movie("Movie C")
        items = listOf(a, b, c)
        setContent {
            FindroidTheme {
                LazyColumn {
                    items(
                        listOf(HomeSection(sectionId, UiText.DynamicString("Row"), items)),
                        key = { it.id },
                    ) { section ->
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
        val start = leftOf("Movie A")
        val second = leftOf("Movie B")

        // C, already in the row, moves to the front.
        mainClock.autoAdvance = false
        items = listOf(c.copy(playbackPositionTicks = 1), a, b)
        repeat(EphyraMotion.DURATION_MEDIUM / 2 / 16 + 3) {
            mainClock.advanceTimeByFrame()
            waitForIdle()
        }
        val halfway = leftOf("Movie A")
        mainClock.autoAdvance = true
        waitForIdle()

        assertTrue(halfway > start, message = "$halfway should be past $start")
        assertTrue(halfway < second, message = "$halfway should be short of $second")
        assertEquals(second, leftOf("Movie A"), absoluteTolerance = 1f)
        onNodeWithText("Movie C").assertLeftPositionInRootIsEqualTo(24.dp)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun phonePortrait() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun phoneLandscape() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w1024dp-h640dp")
    fun tablet8() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun tablet10Landscape() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun tablet10Portrait() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w841dp-h701dp")
    fun foldUnfolded() = runAndroidComposeUiTest<ComponentActivity> { check() }

    @Test
    @Config(qualifiers = "w1600dp-h900dp")
    fun chromebook13() = runAndroidComposeUiTest<ComponentActivity> { check() }
}
