package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.application.downloads.port.DownloadProgress
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #373: an episode row of the season page offers Download only when the server allows the episode
 * to be downloaded. A download that is already there, running or failed keeps its control.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class EpisodeRowDownloadTest {
    private val allowed = dummyEpisode.copy(canDownload = true)
    private val notAllowed = dummyEpisode.copy(canDownload = false)

    @Test
    fun `an allowed episode offers Download`() =
        runAndroidComposeUiTest<ComponentActivity> {
            assertNotNull(episodeRowDownloadClick(allowed, removalPending = false) {})
        }

    @Test
    fun `an episode the server does not allow offers no Download`() =
        runAndroidComposeUiTest<ComponentActivity> {
            assertNull(episodeRowDownloadClick(notAllowed, removalPending = false) {})
        }

    @Test
    fun `an episode whose removal waits on Undo offers no Download`() =
        runAndroidComposeUiTest<ComponentActivity> {
            assertNull(episodeRowDownloadClick(allowed, removalPending = true) {})
        }

    @Test
    fun `the row of an episode the server does not allow has no Download button`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showRow(DownloadProgress())

            onAllNodesWithContentDescription(text(CoreR.string.download_button_description))
                .assertCountEquals(0)
        }

    @Test
    fun `a downloaded episode the server does not allow still offers Remove`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showRow(DownloadProgress(stage = DownloadStageView.FINISHED, progress = 1f))

            onNodeWithContentDescription(text(CoreR.string.remove_download)).assertExists()
        }

    @Test
    fun `a running download of an episode the server does not allow still offers Cancel`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showRow(DownloadProgress(stage = DownloadStageView.RUNNING, progress = 0.4f))

            onNodeWithContentDescription(text(CoreR.string.cancel_download)).assertExists()
        }

    @Test
    fun `a failed download of an episode the server does not allow still offers Retry`() =
        runAndroidComposeUiTest<ComponentActivity> {
            showRow(DownloadProgress(stage = DownloadStageView.FAILED))

            onNodeWithContentDescription(text(CoreR.string.retry_download)).assertExists()
        }

    private fun AndroidComposeUiTest<ComponentActivity>.showRow(progress: DownloadProgress) {
        setContent {
            EpisodeDownloadControl(
                downloadProgress = progress,
                onDownloadClick = episodeRowDownloadClick(notAllowed, removalPending = false) {},
                onCancelClick = {},
                onRetryClick = {},
                onRemoveClick = {},
            )
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.text(id: Int) = activity!!.getString(id)
}
