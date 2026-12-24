package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class PcmSpeechInputTest {
    @Test
    fun completeWindowPreservesSamplesAndDiscardsPreroll() {
        val capture = PcmSpeechInput(10000)
        capture.add(ShortArray(1600) { -1 }, -100_000L)
        val expected = ShortArray(160000) { (it % 32768).toShort() }
        for (i in 0 until 10) capture.add(expected.copyOfRange(i * 16000, (i + 1) * 16000), i * 1_000_000L)
        assertContentEquals(expected, assertNotNull(capture.finish()))
        capture.clear()
        assertNull(capture.finish())
    }

    @Test
    fun gapOrOverlapIsRejected() {
        for (second in listOf(1_100_000L, 900_000L)) {
            val capture = PcmSpeechInput(10000)
            capture.add(ShortArray(16000), 0L)
            capture.add(ShortArray(16000), second)
            for (i in 2 until 10) capture.add(ShortArray(16000), i * 1_000_000L)
            assertNull(capture.finish())
        }
    }

    @Test
    fun incompleteOriginAndEndAreRejected() {
        val late = PcmSpeechInput(10000)
        for (i in 1 until 10) late.add(ShortArray(16000), i * 1_000_000L)
        assertNull(late.finish())
        val short = PcmSpeechInput(10000)
        for (i in 0 until 9) short.add(ShortArray(16000), i * 1_000_000L)
        assertNull(short.finish())
    }

    @Test
    fun toleratesOneSampleRoundingAndClipsActualEnd() {
        val capture = PcmSpeechInput(10000)
        for (i in 0 until 9) capture.add(ShortArray(16000) { 7 }, i * 1_000_000L)
        capture.add(ShortArray(8000) { 7 }, 9_000_062L)
        capture.add(ShortArray(9000) { 7 }, 9_500_000L)
        assertContentEquals(ShortArray(160000) { 7 }, assertNotNull(capture.finish()))
    }
}
