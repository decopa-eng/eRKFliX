package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPresentationControlsTest {
    @Test
    fun defaultsPreserveAspectAndNormalSubtitleSize() {
        val defaults = LocalPresentationSettings()
        assertEquals(LocalAspect.FIT, defaults.aspect)
        assertEquals(LocalSubtitleSize.NORMAL, defaults.subtitleSize)
        assertTrue(LocalSubtitleSize.SMALL.fraction < LocalSubtitleSize.NORMAL.fraction)
        assertTrue(LocalSubtitleSize.NORMAL.fraction < LocalSubtitleSize.LARGE.fraction)
        assertEquals(LocalSubtitleSize.NORMAL, defaults.copy(aspect = LocalAspect.ZOOM).subtitleSize)
    }

    @Test
    fun speedChoicesUseTurkishDecimalSeparatorAndIncludeNormalSpeed() {
        assertEquals(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f), localPlaybackSpeeds)
        assertEquals("0,75×", speedLabel(0.75f))
        assertEquals("1×", speedLabel(1f))
        assertEquals("2×", speedLabel(2f))
    }
}
