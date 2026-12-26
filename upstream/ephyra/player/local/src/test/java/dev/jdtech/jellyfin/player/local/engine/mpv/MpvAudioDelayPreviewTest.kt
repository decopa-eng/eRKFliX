package dev.jdtech.jellyfin.player.local.engine.mpv

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class MpvAudioDelayPreviewTest {
    private val queue = MpvCallQueue("mpv-delay-preview-test")
    private val preview = MpvAudioDelayPreview(queue)
    private val writes = mutableListOf<Double>()
    private val results = mutableListOf<Int?>()
    private var value = 0.0
    private val deferred = mutableListOf<() -> Unit>()

    @AfterEach fun close() { queue.close {} }

    private fun drain() { assertTrue(queue.runBounded(2000) {}) }

    private fun request(ms: Int, path: String? = "/clip", count: Int? = 1,
        format: String? = "s16", read: () -> Double? = { value },
        deliver: (() -> Unit) -> Unit = { it() }): Boolean =
        preview.request(setOf("/clip", "file:///clip"), ms, { path }, { count }, { format },
            { value = it; writes.add(it) }, read, deliver, results::add)

    @Test fun closedQueueRejectsRequestInsteadOfReportingQueued() {
        queue.close {}
        assertFalse(request(350))
        assertEquals(emptyList(), writes)
        assertEquals(emptyList(), results)
    }

    @Test fun queuedRequestUsesPathSnapshot() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        queue.post { entered.countDown(); release.await(5, TimeUnit.SECONDS) }
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        val paths = mutableSetOf("/clip")
        try {
            assertTrue(preview.request(paths, 350, { "/clip" }, { 1 }, { "s16" },
                { value = it; writes.add(it) }, { value }, { it() }, results::add))
            paths.clear()
            paths.add("/other")
        } finally { release.countDown() }
        drain()
        assertEquals(listOf(0.35), writes)
        assertEquals(listOf<Int?>(350), results)
    }

    @Test fun signedBoundsAndReadback() {
        for (ms in listOf(-1000, -250, 0, 350, 1000)) {
            assertTrue(request(ms))
            drain()
        }
        assertEquals(listOf(-1.0, -0.25, 0.0, 0.35, 1.0), writes)
        assertEquals(listOf<Int?>(-1000,-250,0,350,1000), results)
        for (ms in listOf(Int.MIN_VALUE,-1001,1001,Int.MAX_VALUE)) assertFalse(request(ms))
        drain()
        assertEquals(5, writes.size)
    }

    @Test fun unknownEncodedOrForeignNativeStateRejectsWithoutWrite() {
        for (format in listOf(null, "", "spdif-ac3", "spdif-dts", "unknown")) {
            assertTrue(request(100, format = format)); drain()
        }
        assertTrue(request(100, path = "/other")); drain()
        assertTrue(request(100, count = 2)); drain()
        assertTrue(request(100, count = null)); drain()
        assertEquals(emptyList(), writes)
        assertEquals(List<Int?>(8) { null }, results)
    }

    @Test fun failedReadbackDoesNotClaimApplication() {
        for (readback in listOf(null, Double.NaN, Double.POSITIVE_INFINITY, 0.1)) {
            assertTrue(request(350, read = { readback })); drain()
        }
        assertEquals(List<Int?>(4) { null }, results)
    }

    @Test fun supersededQueuedRequestCannotWriteAfterReset() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        queue.post { entered.countDown(); release.await(2, TimeUnit.SECONDS) }
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        try {
            assertTrue(request(350))
            preview.reset { value = 0.0; writes.add(0.0) }
        } finally { release.countDown() }
        drain()
        assertEquals(listOf(0.0), writes)
        assertEquals(emptyList(), results)
    }

    @Test fun onlyLatestPendingRequestWritesAndLateDeliveryIsIgnored() {
        assertTrue(request(100, deliver = deferred::add)); drain()
        assertTrue(request(-250, deliver = deferred::add)); drain()
        assertEquals(2, deferred.size)
        deferred.forEach { it() }
        assertEquals(listOf<Int?>(-250), results)
        assertTrue(request(500, deliver = deferred::add)); drain()
        preview.reset { value = 0.0; writes.add(0.0) }; drain()
        deferred.last()()
        assertEquals(listOf<Int?>(-250), results)
        assertEquals(0.0, value)
    }
}
