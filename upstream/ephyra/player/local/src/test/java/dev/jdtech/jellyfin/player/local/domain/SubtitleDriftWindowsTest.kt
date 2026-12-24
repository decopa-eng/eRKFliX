package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.*
import org.junit.jupiter.api.Test

class SubtitleDriftWindowsTest {
    private fun cue(id:Int,start:Long,end:Long)=SafeSubtitleCues.Cue(id,start,end,"Cue")
    @Test fun exactIndependentWindowsBracketWholeTrack() {
        val cues=listOf(cue(1,60_001,65_000),cue(2,170_000,172_000),cue(3,295_000,299_999))
        assertEquals(listOf(60_000L,180_000L,300_000L),SubtitleDriftWindows.centers(cues,330_000))
    }
    @Test fun rejectsUnmeasuredEarlyLateAndShortSpan() {
        assertNull(SubtitleDriftWindows.centers(listOf(cue(1,19_999,250_000)),300_000))
        assertNull(SubtitleDriftWindows.centers(listOf(cue(1,60_000,280_001)),300_000))
        assertNull(SubtitleDriftWindows.centers(listOf(cue(1,60_000,179_900)),300_000))
    }
    @Test fun limitsWorkOnLongFilmAndIncludesOverlappingCueEnd() {
        val cues=listOf(cue(1,30_000,32_000),cue(2,100_000,7_000_000),cue(3,105_000,106_000))
        val windows=assertNotNull(SubtitleDriftWindows.centers(cues,7_100_000))
        assertEquals(5,windows.size)
        assertEquals(30_000L,windows.first())
        assertEquals(7_000_000L,windows.last())
        assertTrue(windows.zipWithNext().all{(a,b)->b-a>=40_000})
    }
}
