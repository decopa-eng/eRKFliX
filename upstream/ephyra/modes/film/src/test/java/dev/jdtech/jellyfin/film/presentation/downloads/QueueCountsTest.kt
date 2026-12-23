package dev.jdtech.jellyfin.film.presentation.downloads

import dev.jdtech.jellyfin.application.downloads.port.DownloadProgress
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/** #546: the Downloads header counts failed downloads apart from the ones still on their way. */
class QueueCountsTest {
    private fun entries(vararg statuses: DownloadStageView) = statuses.map { status ->
        ActiveDownload(
            item = dummyEpisode,
            progress = DownloadProgress(stage = status),
            downloadId = null,
        )
    }

    @Test
    fun `every entry failed`() {
        val counts = entries(DownloadStageView.FAILED, DownloadStageView.FAILED).queueCounts()

        assertEquals(QueueCounts(active = 0, failed = 2), counts)
    }

    @Test
    fun `running, waiting and failed entries`() {
        val counts =
            entries(
                    DownloadStageView.RUNNING,
                    DownloadStageView.PAUSED,
                    DownloadStageView.QUEUED,
                    DownloadStageView.FAILED,
                )
                .queueCounts()

        assertEquals(QueueCounts(active = 3, failed = 1), counts)
    }

    @Test
    fun `nothing failed`() {
        val counts =
            entries(
                    DownloadStageView.WAITING_FOR_NETWORK,
                    DownloadStageView.RUNNING,
                    DownloadStageView.FINISHED,
                )
                .queueCounts()

        assertEquals(QueueCounts(active = 3, failed = 0), counts)
    }
}
