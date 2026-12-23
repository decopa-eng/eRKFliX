package dev.jdtech.jellyfin.domain.downloads.rule

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/**
 * #970, ADR 0003 step 8: the percentage `Downloader.getProgress` reports for an engine task, as
 * `DownloaderImpl` worked it out before the rule moved to `domain`.
 */
class TransferPercentTest {

    @Test
    fun `a finished transfer is 100, whatever its numbers`() {
        assertEquals(100, transferPercent(true, false, 0L, -1L))
        assertEquals(100, transferPercent(true, false, 10L, 1_000L))
    }

    @Test
    fun `a running transfer of a known size is its share, rounded down`() {
        assertEquals(0, transferPercent(false, true, 0L, 1_000L))
        assertEquals(33, transferPercent(false, true, 1L, 3L))
        assertEquals(99, transferPercent(false, true, 999L, 1_000L))
        assertEquals(50, transferPercent(false, true, 4_000_000_000L, 8_000_000_000L))
    }

    @Test
    fun `a running transfer of an unknown size is not known`() {
        assertEquals(-1, transferPercent(false, true, 500L, -1L))
        assertEquals(-1, transferPercent(false, true, 500L, 0L))
    }

    @Test
    fun `a pending, paused or failed transfer is not known, whatever its numbers`() {
        assertEquals(-1, transferPercent(false, false, 500L, 1_000L))
    }
}
