package dev.jdtech.jellyfin.utils.download

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for the pure helper functions in MediaDownloadEngine.kt: [resolveResumePlan] and
 * [parseContentRangeTotal]. The network rule's tests moved to `domain` with it (`NetworkPauseTest`,
 * ADR 0003 step 8).
 *
 * These functions are file-top-level `internal` helpers so they are directly accessible here (same
 * package, test source set).
 */
class MediaDownloadEngineHelpersTest {

    // ── resolveResumePlan ────────────────────────────────────────────────────

    @Test
    fun `206 with parseable Content-Range total uses that total`() {
        val plan =
            resolveResumePlan(
                code = 206,
                existingLength = 500L,
                contentLength = 524L,
                contentRangeTotal = 1024L,
            )
        assertEquals(500L, plan.startByte)
        assertEquals(1024L, plan.totalBytes)
        assertFalse(plan.complete)
    }

    @Test
    fun `206 without Content-Range total falls back to existingLength plus contentLength`() {
        val plan =
            resolveResumePlan(
                code = 206,
                existingLength = 200L,
                contentLength = 824L,
                contentRangeTotal = -1L,
            )
        assertEquals(200L, plan.startByte)
        assertEquals(1024L, plan.totalBytes)
        assertFalse(plan.complete)
    }

    @Test
    fun `206 without Content-Range and unknown contentLength yields unknown total`() {
        val plan =
            resolveResumePlan(
                code = 206,
                existingLength = 200L,
                contentLength = -1L,
                contentRangeTotal = -1L,
            )
        assertEquals(200L, plan.startByte)
        assertEquals(-1L, plan.totalBytes)
        assertFalse(plan.complete)
    }

    @Test
    fun `200 truncates file to 0 and uses contentLength as total`() {
        val plan =
            resolveResumePlan(
                code = 200,
                existingLength = 500L,
                contentLength = 2048L,
                contentRangeTotal = -1L,
            )
        assertEquals(0L, plan.startByte)
        assertEquals(2048L, plan.totalBytes)
        assertFalse(plan.complete)
    }

    @Test
    fun `200 with unknown contentLength yields unknown total`() {
        val plan =
            resolveResumePlan(
                code = 200,
                existingLength = 0L,
                contentLength = -1L,
                contentRangeTotal = -1L,
            )
        assertEquals(0L, plan.startByte)
        assertEquals(-1L, plan.totalBytes)
        assertFalse(plan.complete)
    }

    @Test
    fun `416 marks file as already complete`() {
        val plan =
            resolveResumePlan(
                code = 416,
                existingLength = 1024L,
                contentLength = -1L,
                contentRangeTotal = -1L,
            )
        assertEquals(1024L, plan.startByte)
        assertEquals(1024L, plan.totalBytes)
        assertTrue(plan.complete)
    }

    // ── parseContentRangeTotal ───────────────────────────────────────────────

    @Test
    fun `parses standard Content-Range header correctly`() {
        assertEquals(1024L, parseContentRangeTotal("bytes 200-1023/1024"))
    }

    @Test
    fun `wildcard total returns minus one`() {
        assertEquals(-1L, parseContentRangeTotal("bytes 0-0/*"))
    }

    @Test
    fun `null header returns minus one`() {
        assertEquals(-1L, parseContentRangeTotal(null))
    }

    @Test
    fun `malformed header without slash returns minus one`() {
        assertEquals(-1L, parseContentRangeTotal("bytes 200-1023"))
    }

    @Test
    fun `malformed total string returns minus one`() {
        assertEquals(-1L, parseContentRangeTotal("bytes 200-1023/abc"))
    }

    @Test
    fun `large Content-Range total is parsed correctly`() {
        assertEquals(5_368_709_120L, parseContentRangeTotal("bytes 0-999999/5368709120"))
    }

    @Test
    fun `zero total parses to zero`() {
        assertEquals(0L, parseContentRangeTotal("bytes 0-0/0"))
    }
}
