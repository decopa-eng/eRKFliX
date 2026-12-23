package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.downloads.model.DownloadFacts
import dev.jdtech.jellyfin.domain.downloads.model.DownloadStage
import dev.jdtech.jellyfin.domain.downloads.model.Transfer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 6: what the queue starts next, as the queue chose it before the rule moved
 * here. The queue's own tests (`DownloadQueue*Test` in `application`) run it in the queue.
 */
class NextDownloadsTest {

    @Test
    fun `a queued download may start once its retry time has come, not while it starts`() {
        assertTrue(queued("a").mayStart(NOW))
        assertTrue(queued("a", retryAt = NOW).mayStart(NOW))
        assertFalse(queued("a", retryAt = NOW + 1).mayStart(NOW))
        assertFalse(queued("a", startAttemptId = 1L).mayStart(NOW))
    }

    @Test
    fun `no other stage may start`() {
        val facts = facts("a")
        val others =
            listOf(
                DownloadStage.Running(facts, TRANSFER),
                DownloadStage.Paused(facts, TRANSFER),
                DownloadStage.Finalizing(facts, TRANSFER),
                DownloadStage.Finished(facts, TRANSFER),
                DownloadStage.Failed(facts, reason = null, resumesWhenServerReturns = true),
            )
        for (stage in others) assertFalse(stage.mayStart(NOW), "$stage")
    }

    @Test
    fun `running, paused and finalizing downloads hold a slot, the others do not`() {
        val facts = facts("a")
        assertTrue(DownloadStage.Running(facts, TRANSFER).holdsSlot)
        assertTrue(DownloadStage.Paused(facts, TRANSFER).holdsSlot)
        assertTrue(DownloadStage.Finalizing(facts, TRANSFER).holdsSlot)
        assertFalse(queued("a").holdsSlot)
        assertFalse(DownloadStage.Finished(facts, TRANSFER).holdsSlot)
        assertFalse(DownloadStage.Failed(facts, null, resumesWhenServerReturns = false).holdsSlot)
    }

    @Test
    fun `the free slots go to the downloads that may start, in the queue's order`() {
        val queue =
            listOf(
                DownloadStage.Running(facts("running"), TRANSFER),
                queued("backoff", retryAt = NOW + 1),
                queued("first"),
                queued("starting", startAttemptId = 7L),
                queued("second"),
                queued("third"),
            )

        assertEquals(listOf("first", "second"), started(queue, maxConcurrent = 3))
    }

    @Test
    fun `a paused download keeps its slot`() {
        val queue = listOf(DownloadStage.Paused(facts("paused"), TRANSFER), queued("next"))

        assertEquals(emptyList(), started(queue, maxConcurrent = 1))
        assertEquals(listOf("next"), started(queue, maxConcurrent = 2))
    }

    @Test
    fun `nothing starts without a network or without a free slot`() {
        val queue = listOf(queued("a"), queued("b"))

        assertEquals(emptyList(), started(queue, maxConcurrent = 2, online = false))
        assertEquals(emptyList(), started(queue, maxConcurrent = 0))
        // More downloads hold a slot than the setting allows (it was lowered): none is free.
        val full = listOf(DownloadStage.Running(facts("r"), TRANSFER), queued("a"))
        assertEquals(emptyList(), started(full + full, maxConcurrent = 1))
    }

    private fun started(
        queue: List<DownloadStage>,
        maxConcurrent: Int,
        online: Boolean = true,
    ): List<String> =
        nextDownloads(queue, { it }, NOW, maxConcurrent, online).map { it.facts.itemId.value }

    private fun queued(id: String, retryAt: Long? = null, startAttemptId: Long? = null) =
        DownloadStage.Queued(facts(id), retryAt, waitingForNetwork = false, startAttemptId)

    private fun facts(id: String) =
        DownloadFacts(ItemId(id), maxBitrate = null, smartQueued = false, addedAt = 0L)

    private companion object {
        const val NOW = 1_000_000L
        val TRANSFER = Transfer(downloadId = 1L, startedAt = 0L, isTranscode = false)
    }
}
