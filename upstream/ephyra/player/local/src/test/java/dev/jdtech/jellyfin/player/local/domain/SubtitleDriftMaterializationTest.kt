package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.*
import org.junit.jupiter.api.Test

class SubtitleDriftMaterializationTest {
    private fun anchor(time:Long,delay:Int,margin:Double=0.2)=
        SubtitleDelayAnchor(time,SubtitleAlignment(delay,0.9,margin))
    private val positive=listOf(anchor(60_000,1000),anchor(180_000,1600),anchor(300_000,2200))
    private val original=listOf(
        SafeSubtitleCues.Cue(3,60_000,62_000,"First line\nSecond line"),
        SafeSubtitleCues.Cue(7,61_500,63_000,"Overlapping cue"),
        SafeSubtitleCues.Cue(9,180_000,181_000,"Middle"),
        SafeSubtitleCues.Cue(15,299_000,300_000,"Last")
    )

    @Test fun fullSpanPositiveCorrectionPreservesIdsTextOrderAndOriginal() {
        val before=SafeSubtitleCues.render(original)
        val actual=SafeSubtitleCues.correctDrift(original,positive,320_000)
        assertEquals(listOf(61_000L,62_508L,181_600L,301_195L),actual.map{it.startMs})
        assertEquals(listOf(63_010L,64_015L,182_605L,302_200L),actual.map{it.endMs})
        assertEquals(original.map{it.id to it.text},actual.map{it.id to it.text})
        assertTrue(actual[1].startMs<actual[0].endMs)
        assertEquals(actual,SafeSubtitleCues.parse(SafeSubtitleCues.render(actual)))
        assertEquals(before,SafeSubtitleCues.render(original))
    }
    @Test fun negativeDriftAlsoPreservesEveryCue() {
        val negative=listOf(anchor(60_000,-200),anchor(180_000,-800),anchor(300_000,-1400))
        val actual=SafeSubtitleCues.correctDrift(original,negative,320_000)
        assertEquals(59_800L,actual.first().startMs)
        assertEquals(179_200L,actual[2].startMs)
        assertEquals(298_600L,actual.last().endMs)
        assertEquals(original.map{it.text},actual.map{it.text})
    }
    @Test fun neverExtrapolatesEvenOneEndpointOrClampsMediaBoundary() {
        val before=SafeSubtitleCues.render(original)
        val early=original.toMutableList().apply{this[0]=this[0].copy(startMs=59_999)}
        val late=original.toMutableList().apply{this[lastIndex]=last().copy(endMs=300_001)}
        assertFailsWith<IllegalArgumentException>{SafeSubtitleCues.correctDrift(early,positive,320_000)}
        assertFailsWith<IllegalArgumentException>{SafeSubtitleCues.correctDrift(late,positive,320_000)}
        assertFailsWith<IllegalArgumentException>{SafeSubtitleCues.correctDrift(original,positive,301_000)}
        assertEquals(before,SafeSubtitleCues.render(original))
    }
    @Test fun rejectsLowConfidenceConstantAndConflictingFits() {
        for(anchors in listOf(
            listOf(anchor(60_000,1000),anchor(180_000,1600,0.01),anchor(300_000,2200)),
            listOf(anchor(60_000,1000),anchor(180_000,1000),anchor(300_000,1000)),
            listOf(anchor(60_000,1000),anchor(180_000,0),anchor(300_000,2200))
        ))assertFailsWith<IllegalArgumentException>{SafeSubtitleCues.correctDrift(original,anchors,320_000)}
    }
}
