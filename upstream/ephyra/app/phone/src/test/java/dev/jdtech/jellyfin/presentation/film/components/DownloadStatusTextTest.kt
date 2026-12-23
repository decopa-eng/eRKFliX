package dev.jdtech.jellyfin.presentation.film.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import dev.jdtech.jellyfin.application.downloads.port.DownloadProgress
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.core.presentation.downloader.DownloaderState
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import dev.jdtech.jellyfin.film.presentation.downloads.ActiveDownload
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #558: a download waiting for the network says so on the item page as in the Downloads row. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class DownloadStatusTextTest {
    private val AndroidComposeUiTest<ComponentActivity>.waiting
        get() = activity!!.getString(CoreR.string.download_waiting_for_network)

    @Test
    fun `the item page's card says Waiting for network`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    DownloaderCard(
                        state = DownloaderState(stage = DownloadStageView.PAUSED),
                        onCancelClick = {},
                        onRetryClick = {},
                    )
                }
            }

            onNodeWithText(waiting).assertIsDisplayed()
        }

    @Test
    fun `the Downloads row says Waiting for network`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    ActiveDownloadRow(
                        activeDownload =
                            ActiveDownload(
                                item = dummyEpisode,
                                progress = DownloadProgress(stage = DownloadStageView.PAUSED),
                                downloadId = 1L,
                            ),
                        shape = RoundedCornerShape(0),
                        onCancelClick = {},
                        onRetryClick = {},
                    )
                }
            }

            onNodeWithText(waiting, substring = true).assertIsDisplayed()
        }

    @Test
    fun `the item page's card says Waiting for network for a queued download without one`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setContent {
                FindroidTheme {
                    DownloaderCard(
                        state = DownloaderState(stage = DownloadStageView.WAITING_FOR_NETWORK),
                        onCancelClick = {},
                        onRetryClick = {},
                    )
                }
            }

            onNodeWithText(waiting).assertIsDisplayed()
        }

    @Test
    fun `every stage reads the same on the item page and in the Downloads row, but queued`() =
        runAndroidComposeUiTest<ComponentActivity> {
            // #970, step 7: what the engine's statuses and the queue's states said before.
            val row =
                mapOf(
                    DownloadStageView.QUEUED to CoreR.string.download_queued,
                    DownloadStageView.WAITING_FOR_NETWORK to
                        CoreR.string.download_waiting_for_network,
                    DownloadStageView.RUNNING to CoreR.string.download_downloading,
                    DownloadStageView.PAUSED to CoreR.string.download_waiting_for_network,
                    DownloadStageView.FINISHED to CoreR.string.download_completed,
                    DownloadStageView.FAILED to CoreR.string.download_failed,
                )
            val itemPage = row + (DownloadStageView.QUEUED to CoreR.string.download_pending)
            assertEquals(DownloadStageView.entries.toSet(), row.keys)
            row.forEach { (stage, text) -> assertEquals(text, downloadStageTextRes(stage)) }
            itemPage.forEach { (stage, text) ->
                assertEquals(text, downloadStageTextRes(stage, onItemPage = true))
            }
            assertEquals(null, downloadStageTextRes(null))
            assertEquals(null, downloadStageTextRes(null, onItemPage = true))
        }
}
