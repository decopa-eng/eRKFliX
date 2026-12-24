package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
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

    @Test
    fun stereoDownmixAndResamplingPreserveDcAndSampleCount() {
        val capture = PcmSpeechInput(10000,48000,2)
        val second = ShortArray(96000) { if (it % 2 == 0) 1000 else 3000 }
        for (i in 0 until 10) capture.add(second,i * 1_000_000L)
        val actual = assertNotNull(capture.finish())
        assertContentEquals(ShortArray(160000) { 2000 }, actual)
    }

    @Test
    fun decimatorPassesSpeechBandAndAttenuatesAliasControl() {
        fun measure(frequency: Int): Double {
            val capture = PcmSpeechInput(10000,48000,1)
            val second = ShortArray(48000) { (12000 * sin(2 * PI * frequency * it / 48000)).toInt().toShort() }
            for (i in 0 until 10) capture.add(second,i * 1_000_000L)
            val values = assertNotNull(capture.finish())
            return sqrt((100 until values.size-100).map { values[it].toDouble() }.sumOf { it * it } / (values.size-200))
        }
        assertTrue(measure(1000) in 8200.0..8700.0)
        assertTrue(measure(12000) < 100.0)
    }

    @Test
    fun unsupportedFormatAndPartialStereoFrameReject() {
        assertFailsWith<IllegalArgumentException> { PcmSpeechInput(10000,44100,2) }
        assertFailsWith<IllegalArgumentException> { PcmSpeechInput(10000,48000,6) }
        val capture = PcmSpeechInput(10000,48000,2)
        capture.add(ShortArray(3),0)
        assertNull(capture.finish())
    }
}
