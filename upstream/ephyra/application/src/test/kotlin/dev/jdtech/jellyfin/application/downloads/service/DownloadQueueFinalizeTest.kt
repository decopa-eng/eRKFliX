package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.downloads.port.DownloadStart
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.testing.FakeDownloader
import dev.jdtech.jellyfin.testing.TestDownloadSettings
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/**
 * CE (#848): a download whose transfer finished but whose finalizing (the rename of the `.download`
 * file, the Room write) failed was published as Completed at 100%, while the item was not there. It
 * now ends as failed, with Retry, and is never shown as completed.
 */
class DownloadQueueFinalizeTest {
    private val item = episode()
    private val downloader =
        FakeDownloader().apply {
            // Each start is a new transfer that runs until the test says it is done; a retried
            // one finds its file complete and finishes at once.
            onStart = {
                progress = if (starts.size > 1) FakeDownloader.SUCCEEDED else FakeDownloader.RUNNING
                DownloadStart.Started(starts.size.toLong())
            }
        }
    private val observer = CoroutineScope(Dispatchers.Unconfined)

    @AfterEach
    fun tearDown() {
        observer.cancel()
    }

    @Test
    fun `a download whose finalizing returns false ends as failed, never as completed`() = runTest {
        downloader.finalize = { false }
        assertFailsToFinalize()
    }

    @Test
    fun `a download whose finalizing throws ends as failed, never as completed`() = runTest {
        downloader.finalize = { throw IllegalStateException("database or disk is full") }
        assertFailsToFinalize()
    }

    @Test
    fun `retry after a failed finalizing finishes the download`() = runTest {
        downloader.finalize = { false }
        val queue = queue()
        queue.enqueue(item)
        await(queue) { it.single().stage is DownloadStage.Running }
        downloader.progress = FakeDownloader.SUCCEEDED
        await(queue) { it.single().stage is DownloadStage.Failed }

        downloader.finalize = { true }
        queue.retry(item.id)
        await(queue) { it.single().stage is DownloadStage.Finished }

        assertEquals(2, downloader.starts.size)
        assertEquals(100, queue.entries.value.single().progress)
    }

    @Test
    fun `a download that finalizes is completed as before`() = runTest {
        downloader.finalize = { true }
        val queue = queue()
        queue.enqueue(item)
        await(queue) { it.single().stage is DownloadStage.Running }
        downloader.progress = FakeDownloader.SUCCEEDED
        await(queue) { it.single().stage is DownloadStage.Finished }

        val entry = queue.entries.value.single()
        assertEquals(100, entry.progress)
        assertEquals(1, downloader.finalized.size)
        awaitIdle(queue)
    }

    private suspend fun TestScope.assertFailsToFinalize() {
        val queue = queue()
        val published = CopyOnWriteArrayList<List<DownloadQueue.Entry>>()
        queue.entries.onEach { published.add(it) }.launchIn(observer)
        queue.enqueue(item)
        await(queue) { it.single().stage is DownloadStage.Running }

        downloader.progress = FakeDownloader.SUCCEEDED
        await(queue) { it.single().stage is DownloadStage.Failed }
        awaitIdle(queue)

        val completed = published.filter { entries ->
            entries.any { it.stage is DownloadStage.Finished }
        }
        assertEquals(0, completed.size, message = "Published as completed: $completed")
        val entry = queue.entries.value.single()
        val error = entry.failure
        assertEquals(TestQueueTexts.DOWNLOADING_ERROR, (error as DownloadText.Resource).resId)
        // A local failure the queue cannot fix by itself waits for the user's Retry: no auto-retry
        // that downloads the file again behind their back.
        assertEquals(0, entry.retryCount)
        assertNull(entry.retryAt)
        assertEquals(1, downloader.starts.size)
    }

    private fun TestScope.awaitIdle(queue: DownloadQueue) {
        runQueueUntil({ "The pump never went idle: ${queue.entries.value}" }, TIMEOUT_MS) {
            !queue.pumpActive.value
        }
    }

    private fun TestScope.await(
        queue: DownloadQueue,
        matches: (List<DownloadQueue.Entry>) -> Boolean,
    ) {
        runQueueUntil({ "The queue never reached the state: ${queue.entries.value}" }, TIMEOUT_MS) {
            matches(queue.entries.value)
        }
    }

    private fun TestScope.queue(): DownloadQueue =
        queueInVirtualTime(
            downloader = downloader,
            settings = TestDownloadSettings(maxConcurrentDownloads = 1),
            downloadSources = unusedSources(),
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
        const val TIMEOUT_MS = 8_000L
    }
}
