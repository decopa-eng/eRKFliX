package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.application.downloads.port.DownloadStart
import dev.jdtech.jellyfin.application.downloads.port.Downloader
import dev.jdtech.jellyfin.domain.downloads.model.DownloadFailure
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** The download queue's tests read what [FakeDownloader] records; it records what it is told. */
class FakeDownloaderTest {
    private val item = ContractLibrary.items.first()

    @Test
    fun `a start answers what the test set and records the call`() = runTest {
        val downloader = FakeDownloader()
        downloader.startResult = DownloadStart.Started(7L)

        assertEquals(DownloadStart.Started(7L), downloader.downloadItem(item, maxBitrate = 2))
        downloader.onStart = { DownloadStart.Failed(DownloadFailure.NoSources) }
        assertEquals(
            DownloadStart.Failed(DownloadFailure.NoSources),
            downloader.downloadItem(item, smartQueued = true),
        )

        assertEquals(listOf(2, null), downloader.starts.map { it.maxBitrate })
        assertEquals(listOf(false, true), downloader.starts.map { it.smartQueued })
        assertEquals(setOf(7L), downloader.startedIds)
    }

    @Test
    fun `the engine knows only the started ids when the test says so`() = runTest {
        val downloader = FakeDownloader()
        downloader.engineKnowsStartedIdsOnly = true
        downloader.startResult = DownloadStart.Started(3L)
        downloader.downloadItem(item)
        downloader.progressOf[3L] = FakeDownloader.SUCCEEDED

        assertEquals(
            mapOf(3L to FakeDownloader.SUCCEEDED, 4L to FakeDownloader.NO_TASK),
            downloader.getProgress(listOf(3L, 4L)),
        )
        assertEquals(FakeDownloader.NO_TASK, downloader.getProgress(4L))
    }

    @Test
    fun `pending rows are kept until they are removed`() = runTest {
        val downloader = FakeDownloader()
        downloader.savePendingDownload(Downloader.PendingDownload(item, 123L, 1, false))
        assertTrue(downloader.persistedPending.containsKey(item.id))

        downloader.removePendingDownload(item.id)

        assertEquals(1, downloader.savedPending.size)
        assertEquals(listOf(item.id), downloader.removedPending.toList())
        assertTrue(downloader.persistedPending.isEmpty())
    }
}
