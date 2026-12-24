package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class SafeSubtitleCuesTest {
    private val original = "1\n00:00:01,123 --> 00:00:02,500\nHello.\n\n7\n00:00:02,400 --> 00:00:04,001\nGood morning.\nPlease sit.\n"
    private fun cues() = SafeSubtitleCues.parse(original)

    @Test
    fun roundTripPreservesIdsTimingAndMultilineText() {
        val input = cues()
        assertEquals(listOf(1, 7), input.map { it.id })
        assertEquals(1123L, input.first().startMs)
        assertEquals("Good morning.\nPlease sit.", input.last().text)
        assertEquals(input, SafeSubtitleCues.parse(SafeSubtitleCues.render(input)))
        assertEquals(input, SafeSubtitleCues.parse("\uFEFF" + original.replace("\n", "\r\n")))
    }

    @Test
    fun translationPreservesExactTimingAndOriginal() {
        val input = cues()
        val translated = SafeSubtitleCues.translate(input, listOf(
            SafeSubtitleCues.Translation(1, "Merhaba."),
            SafeSubtitleCues.Translation(7, "Günaydın.\nLütfen oturun."),
        ))
        assertEquals(input, cues())
        assertEquals(input.map { Triple(it.id,it.startMs,it.endMs) },
            translated.map { Triple(it.id,it.startMs,it.endMs) })
        assertEquals(translated, SafeSubtitleCues.parse(SafeSubtitleCues.render(translated)))
    }

    @Test
    fun missingDuplicateAndReorderedOutputReject() {
        val one = SafeSubtitleCues.Translation(1, "Bir")
        val two = SafeSubtitleCues.Translation(7, "İki")
        for (outputs in listOf(listOf(one), listOf(one,one), listOf(two,one), listOf(one,two,two))) {
            assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.translate(cues(), outputs) }
        }
    }

    @Test
    fun injectionAndUnsupportedStylingReject() {
        for (bad in listOf("<i>Merhaba</i>", "{\\i1}A", "A\n\nB", "A --> B", "\u202Eabc", "A\u0000B", "")) {
            assertFailsWith<IllegalArgumentException> {
                SafeSubtitleCues.translate(cues(), listOf(SafeSubtitleCues.Translation(1,bad),SafeSubtitleCues.Translation(7,"İki")))
            }
        }
        assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.parse(original.replace("Hello.", "<i>Hello.</i>")) }
    }

    @Test
    fun malformedCuesAreNeverSilentlySkipped() {
        for (bad in listOf(original.replace("00:00:01,123","00:61:01,123"),
            original.replace("\n7\n","\n1\n"), original.replace("00:00:02,500","00:00:00,500"),
            original + "\ninvalid cue", original.replace("00:00:02,400","00:00:00,400"))) {
            assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.parse(bad) }
        }
    }

    @Test
    fun shiftsPreserveCueDurationAndCanBeReversed() {
        val input = cues()
        val shifted = SafeSubtitleCues.shift(input, 500, 10000)
        assertEquals(1623L, shifted.first().startMs)
        assertEquals(input, SafeSubtitleCues.shift(shifted, -500, 10000))
        assertEquals(input.map { it.endMs-it.startMs }, shifted.map { it.endMs-it.startMs })
    }

    @Test
    fun boundaryCrossingRejectsRatherThanClamps() {
        assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.shift(cues(), -1200, 10000) }
        assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.shift(cues(), 500, 4300) }
        assertFailsWith<IllegalArgumentException> { SafeSubtitleCues.shift(cues(), 10001, 20000) }
    }
}
