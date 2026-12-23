package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.downloads.port.DownloadStart
import dev.jdtech.jellyfin.application.downloads.port.Downloader
import dev.jdtech.jellyfin.application.downloads.port.EngineStatus
import dev.jdtech.jellyfin.application.server.port.ServerAvailability
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.testing.FakeDownloader
import dev.jdtech.jellyfin.testing.TestDownloadSettings
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * CE (#912): a download that failed for want of the server (also after an app restart with the
 * server still away) goes on by itself when the server is confirmed again, instead of staying
 * failed until the user presses Retry. One the server refused stays failed.
 */
class DownloadQueueServerReturnTest {
    private val item = episode()
    private val availability = FakeAvailability()
    private val downloader = FakeDownloader()

    @Test
    fun `a download that could not start without the server goes on when it returns`() = runTest {
        downloader.startResult = START_FAILED
        val queue = queue()
        queue.enqueue(item)
        awaitEntry(queue) { it.stage is DownloadStage.Failed }
        assertEquals(1, downloader.starts.size)

        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        availability.confirm()

        awaitEntry(queue) { it.stage is DownloadStage.Running }
        assertEquals(2, downloader.starts.size)
        assertFalse(entry(queue).retryWhenServerReturns)
    }

    @Test
    fun `a download the server refused stays failed when it returns`() = runTest {
        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        downloader.progress = Downloader.Progress(EngineStatus.FAILED, 0, 0L, -1L, httpStatus = 403)
        val queue = queue()
        queue.enqueue(item)
        awaitEntry(queue) { it.stage is DownloadStage.Failed }
        assertFalse(entry(queue).retryWhenServerReturns)

        availability.confirm()

        letQueueRun(500)
        assertTrue(entry(queue).stage is DownloadStage.Failed)
        assertEquals(1, downloader.starts.size)
    }

    @Test
    fun `a download the user removed does not come back when the server returns`() = runTest {
        downloader.startResult = START_FAILED
        val queue = queue()
        queue.enqueue(item)
        awaitEntry(queue) { it.stage is DownloadStage.Failed }
        queue.remove(item.id)
        awaitGone(queue)

        availability.confirm()

        letQueueRun(500)
        assertTrue(queue.entries.value.isEmpty())
        assertEquals(1, downloader.starts.size)
    }

    private fun TestScope.awaitGone(queue: DownloadQueue) {
        runQueueUntil({ "Entry never left the queue: ${queue.entries.value}" }, TIMEOUT_MS) {
            queue.entries.value.none { it.id == item.id }
        }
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
            // No source rows. A remove reads them, and the NotImplementedError it met before ended
            // the remove's coroutine on the queue's own scope, where no test saw it; on the test's
            // scope it fails the test.
            downloadSources = queueSources(),
            serverAvailability = availability,
        )

    private class FakeAvailability : ServerAvailability {
        private val confirmed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override val serverConfirmed = confirmed

        /** Waits for the queue to listen, as the app's server watcher starts before it does. */
        suspend fun confirm() {
            confirmed.subscriptionCount.first { it > 0 }
            confirmed.emit(Unit)
        }
    }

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
        const val TIMEOUT_MS = 8_000L
    }
}
