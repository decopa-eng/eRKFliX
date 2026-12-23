package dev.jdtech.jellyfin.application.downloads.service

import dev.jdtech.jellyfin.application.downloads.port.DownloadEntry
import dev.jdtech.jellyfin.application.downloads.port.DownloadText
import dev.jdtech.jellyfin.domain.catalog.model.Episode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadFacts
import dev.jdtech.jellyfin.domain.downloads.model.DownloadFailure
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStageView
import dev.jdtech.jellyfin.domain.downloads.model.Transfer
import dev.jdtech.jellyfin.domain.downloads.model.TransferProgress
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 7: the queue stores each download's stage, and the screens read its view.
 * What every stage publishes is what the queue's entry state published before: the same stage name,
 * words and numbers, and a queued download keeps its byte counts as before (step 3).
 */
class DownloadQueueStagesTest {
    private val item = episode()
    private val facts = DownloadFacts(item.id, maxBitrate = null, smartQueued = false, addedAt = 0L)
    private val reported =
        TransferProgress(
            percent = 40,
            bytesDownloaded = 400L,
            totalBytes = 1_000L,
            totalBytesEstimated = true,
            bytesPerSecond = 50L,
        )
    private val transfer = Transfer(DOWNLOAD_ID, startedAt = 5L, isTranscode = true, reported)

    @Test
    fun `every stage publishes its view, its words and its numbers`() {
        val words = DownloadText.Dynamic("No space")
        val queued = DownloadStage.Queued(facts)
        val cases =
            listOf(
                // Pending: no download id, no percentage, no speed.
                queued to DownloadEntry(item, DownloadStageView.QUEUED),
                queued.copy(retryAt = 30_000L) to DownloadEntry(item, DownloadStageView.QUEUED),
                // Pending with waitingForNetwork.
                queued.copy(waitingForNetwork = true) to
                    DownloadEntry(item, DownloadStageView.WAITING_FOR_NETWORK),
                DownloadStage.Running(facts, transfer) to
                    published(DownloadStageView.RUNNING, isTranscode = true),
                DownloadStage.Paused(facts, transfer) to
                    published(DownloadStageView.PAUSED, isTranscode = true),
                // Never stored: it showed as Downloading.
                DownloadStage.Finalizing(facts, transfer) to
                    published(DownloadStageView.RUNNING, isTranscode = true),
                DownloadStage.Finished(facts, transfer) to published(DownloadStageView.FINISHED),
                DownloadStage.Failed(facts, DownloadFailure.NoSources, true, transfer) to
                    published(DownloadStageView.FAILED, failure = words),
                // A start that failed: no download id.
                DownloadStage.Failed(facts, DownloadFailure.NoSources, true) to
                    DownloadEntry(item, DownloadStageView.FAILED, failure = words),
            )

        for ((stage, expected) in cases) {
            val entry = stage.toEntry(item, previous = null, failure = words, fromEngine = true)
            assertEquals(expected, entry.toDownloadEntry(), "$stage")
        }
    }

    @Test
    fun `a download queued again keeps its byte counts, without a percentage or a speed`() {
        val running =
            DownloadStage.Running(facts, transfer).toEntry(item, previous = null, fromEngine = true)

        val queued = DownloadStage.Queued(facts.copy(retryCount = 1), retryAt = 30_000L)
        val requeued = queued.toEntry(item, previous = running).toDownloadEntry()

        assertEquals(
            DownloadEntry(
                item,
                DownloadStageView.QUEUED,
                bytesDownloaded = 400L,
                totalBytes = 1_000L,
                totalBytesEstimated = true,
                isTranscode = true,
            ),
            requeued,
        )
    }

    @Test
    fun `a start shows the numbers from before until the engine reports`() {
        val requeued =
            DownloadStage.Queued(facts)
                .toEntry(
                    item,
                    previous =
                        DownloadStage.Running(facts, transfer)
                            .toEntry(item, previous = null, fromEngine = true),
                )

        val started =
            DownloadStage.Running(facts, Transfer(NEXT_ID, startedAt = 9L, isTranscode = false))
                .toEntry(item, previous = requeued)
                .toDownloadEntry()

        assertEquals(
            DownloadEntry(
                item,
                DownloadStageView.RUNNING,
                downloadId = NEXT_ID,
                bytesDownloaded = 400L,
                totalBytes = 1_000L,
                totalBytesEstimated = true,
            ),
            started,
        )
    }

    @Test
    fun `a failure's words go when it leaves the stage`() {
        val failed =
            DownloadStage.Failed(facts, DownloadFailure.NoSources, true)
                .toEntry(item, previous = null, failure = DownloadText.Dynamic("No sources"))

        val retried = DownloadStage.Queued(facts).toEntry(item, previous = failed)

        assertNull(retried.failure)
        assertEquals(DownloadStageView.QUEUED, retried.toDownloadEntry().stage)
    }

    @Test
    fun `a retry resumes the partial the entry was writing (#1109)`() {
        val running =
            DownloadStage.Running(facts, transfer).toEntry(item, previous = null, fromEngine = true)

        val queued = DownloadStage.Queued(facts).toEntry(item, previous = running)

        assertEquals(DOWNLOAD_ID, queued.resumeDownloadId)
        assertNull(queued.downloadId)
    }

    private fun published(
        stage: DownloadStageView,
        failure: DownloadText? = null,
        isTranscode: Boolean = false,
    ) =
        DownloadEntry(
            item = item,
            stage = stage,
            failure = failure,
            downloadId = DOWNLOAD_ID,
            progress = 40,
            bytesDownloaded = 400L,
            totalBytes = 1_000L,
            totalBytesEstimated = true,
            isTranscode = isTranscode,
            bytesPerSecond = 50L,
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
        const val NEXT_ID = 8L
    }
}
