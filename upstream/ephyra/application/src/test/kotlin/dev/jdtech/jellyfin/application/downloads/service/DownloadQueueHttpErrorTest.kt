package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.downloads.port.DownloadStart
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.application.downloads.port.Downloader
import dev.jdtech.jellyfin.application.downloads.port.EngineStatus
import dev.jdtech.jellyfin.application.downloads.port.StoredSource
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.testing.FakeDownloader
import dev.jdtech.jellyfin.testing.TestDownloadSettings
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * CE (#383): a download the server refuses shows why, with its Retry, instead of waiting through
 * three auto-retries. A server error that may pass keeps its auto-retries.
 */
class DownloadQueueHttpErrorTest {
    private val item = episode()

    private val partialRow =
        StoredSource(
            id = "source".toMediaSourceId(),
            itemId = item.id,
            name = "Original",
            type = ItemSourceType.LOCAL,
            path = "/downloads/Show/S01/S01E01 - Episode.ts.download",
            downloadId = DOWNLOAD_ID,
        )

    private val downloader = FakeDownloader()

    @Test
    fun `a download the server refuses fails at once with the status and is not auto-retried`() =
        runTest {
            val queue = refusedDownload(404)

            val entry = entry(queue)
            assertEquals(0, entry.retryCount)
            assertNull(entry.retryAt)
            val error = entry.failure
            val resource = error as DownloadText.Resource
            assertEquals(TestQueueTexts.SERVER_REFUSED, resource.resId)
            assertEquals(listOf(404), resource.args.toList())
            // It stays failed: no auto-retry is waiting.
            letQueueRun(500)
            assertIs<DownloadStage.Failed>(entry(queue).stage)
            assertEquals(1, downloader.starts.size)
        }

    @Test
    fun `a server error that may pass is still auto-retried`() = runTest {
        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        downloader.progress = Downloader.Progress(EngineStatus.FAILED, -1, 0L, -1L, 503)
        val queue = queue()
        queue.enqueue(item)

        awaitEntry(queue) { it.stage is DownloadStage.Queued && it.retryCount == 1 }
    }

    @Test
    fun `retry starts a refused download again`() = runTest {
        val queue = refusedDownload(404)
        downloader.progress = Downloader.Progress(EngineStatus.RUNNING, 0, 0L, -1L)

        queue.retry(item.id)

        awaitEntry(queue) { it.stage is DownloadStage.Running }
        assertEquals(2, downloader.starts.size)
    }

    @Test
    fun `cancelling a refused download removes its partial download`() = runTest {
        val queue = refusedDownload(404)

        queue.remove(item.id)

        runQueueWhile(TIMEOUT_MS) { downloader.cancelled.isEmpty() }
        assertEquals(listOf(item.id to DOWNLOAD_ID), downloader.cancelled.toList())
    }

    private suspend fun TestScope.refusedDownload(code: Int): DownloadQueue {
        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        downloader.progress = Downloader.Progress(EngineStatus.FAILED, -1, 0L, -1L, code)
        val queue = queue()
        queue.enqueue(item)
        awaitEntry(queue) { it.stage is DownloadStage.Failed }
        return queue
    }

    private fun entry(queue: DownloadQueue) = queue.entries.value.first { it.id == item.id }

    private fun TestScope.awaitEntry(
        queue: DownloadQueue,
        matches: (DownloadQueue.Entry) -> Boolean,
    ) {
        runQueueUntil({ "Entry never reached the state: ${queue.entries.value}" }, TIMEOUT_MS) {
            queue.entries.value.firstOrNull { it.id == item.id }?.let(matches) == true
        }
    }

    private fun TestScope.queue(): DownloadQueue =
        queueInVirtualTime(
            downloader = downloader,
            settings = TestDownloadSettings(maxConcurrentDownloads = 1),
            downloadSources =
                queueSources(sources = { id -> listOf(partialRow).filter { it.itemId == id } }),
        )

    private fun episode() =
        Episode(
            id = UUID.randomUUID().toString().toItemId(),
            name = "Episode 1",
            originalTitle = null,
            overview = "",
            indexNumber = 1,
            indexNumberEnd = null,
            parentIndexNumber = 1,
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = true,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = UUID.randomUUID().toString().toItemId(),
            seriesName = "Show",
            seasonId = UUID.randomUUID().toString().toItemId(),
            seasonName = "Season 1",
            communityRating = null,
            people = emptyList(),
            missing = false,
            images = ItemImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )

    private companion object {
        const val DOWNLOAD_ID = 7L
        const val TIMEOUT_MS = 5_000L
    }
}
