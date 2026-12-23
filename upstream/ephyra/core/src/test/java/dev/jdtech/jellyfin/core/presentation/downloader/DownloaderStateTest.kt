package dev.jdtech.jellyfin.core.presentation.downloader

import dev.jdtech.jellyfin.application.downloads.port.DownloadEntry
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import dev.jdtech.jellyfin.models.UiText
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 7: what the item page shows of each stage of its item's download, as it did
 * when it read the queue's entry state and the engine's status numbers.
 */
class DownloaderStateTest {
    private fun entry(stage: DownloadStageView, failure: DownloadText? = null) =
        DownloadEntry(dummyEpisode, stage, failure = failure, downloadId = 7L, progress = 40)

    @Test
    fun `each stage reads as the item page showed it`() {
        val cases =
            mapOf(
                // No entry: no card.
                null to DownloaderState(),
                // "Pending…" with an endless bar, and no progress.
                entry(DownloadStageView.QUEUED) to DownloaderState(DownloadStageView.QUEUED),
                // "Waiting for network", with no progress.
                entry(DownloadStageView.WAITING_FOR_NETWORK) to
                    DownloaderState(DownloadStageView.WAITING_FOR_NETWORK),
                entry(DownloadStageView.RUNNING) to
                    DownloaderState(DownloadStageView.RUNNING, progress = 0.4f),
                entry(DownloadStageView.PAUSED) to
                    DownloaderState(DownloadStageView.PAUSED, progress = 0.4f),
                entry(DownloadStageView.FINISHED) to
                    DownloaderState(DownloadStageView.FINISHED, progress = 1f),
                // The words, and no progress.
                entry(DownloadStageView.FAILED, DownloadText.Dynamic("No space")) to
                    DownloaderState(
                        DownloadStageView.FAILED,
                        errorText = UiText.DynamicString("No space"),
                    ),
                entry(DownloadStageView.FAILED) to DownloaderState(DownloadStageView.FAILED),
            )

        cases.forEach { (entry, expected) ->
            assertEquals(expected, entry.toDownloaderState(), "${entry?.stage}")
        }
    }

    @Test
    fun `the card shows for every stage but a finished download`() {
        val shown = DownloadStageView.entries.filter { DownloaderState(it).isDownloading }

        assertEquals(DownloadStageView.entries - DownloadStageView.FINISHED, shown)
        assertFalse(DownloaderState().isDownloading)
        assertTrue(DownloaderState(DownloadStageView.FAILED).isDownloading)
    }
}
