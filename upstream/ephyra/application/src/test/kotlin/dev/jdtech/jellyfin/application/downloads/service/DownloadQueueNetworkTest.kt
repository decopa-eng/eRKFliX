package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.device.port.NetworkConnectivity
import dev.jdtech.jellyfin.application.downloads.port.DownloadStart
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * CE (#530): a download queued or started without a network waits for it ("Waiting for network")
 * and starts by itself when it returns, instead of failing with "Unknown error".
 */
class DownloadQueueNetworkTest {
    private val item = episode()
    private val connectivity = FakeConnectivity()
    private val downloader = FakeDownloader()

    @Test
    fun `a download queued offline waits for the network and starts when it returns`() = runTest {
        connectivity.online = false
        val queue = queue()
        queue.enqueue(item)

        awaitEntry(queue) { it.waitingForNetwork }
        letQueueRun(500)
        val waiting = entry(queue)
        assertTrue(waiting.stage is DownloadStage.Queued)
        assertEquals(0, downloader.starts.size)

        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        connectivity.online = true

        awaitEntry(queue) { it.stage is DownloadStage.Running }
        assertFalse(entry(queue).waitingForNetwork)
        assertEquals(1, downloader.starts.size)
    }

    @Test
    fun `a start that fails because the network went away waits instead of failing`() = runTest {
        downloader.onStart = {
            connectivity.online = false
            START_FAILED
        }
        val queue = queue()
        queue.enqueue(item)

        awaitEntry(queue) { it.waitingForNetwork }
        val waiting = entry(queue)
        assertTrue(waiting.stage is DownloadStage.Queued)
        assertEquals(0, waiting.retryCount)

        downloader.onStart = null
        downloader.startResult = DownloadStart.Started(DOWNLOAD_ID)
        connectivity.online = true

        awaitEntry(queue) { it.stage is DownloadStage.Running }
        assertEquals(2, downloader.starts.size)
    }

    @Test
    fun `a start that fails while online still fails with its reason`() = runTest {
        downloader.startResult = START_FAILED
        val queue = queue()
        queue.enqueue(item)

        awaitEntry(queue) { it.stage is DownloadStage.Failed }
        // The queue makes the words from the downloader's reason.
        val error = entry(queue).failure
        assertEquals(TestQueueTexts.START_ERROR, (error as DownloadText.Resource).resId)
        assertFalse(entry(queue).waitingForNetwork)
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
            downloadSources = unusedSources(),
            connectivity = connectivity,
        )

    private class FakeConnectivity : NetworkConnectivity {
        @Volatile var online = true

        override fun isOnline() = online

        override fun isMetered() = false

        override fun isRoaming() = false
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
