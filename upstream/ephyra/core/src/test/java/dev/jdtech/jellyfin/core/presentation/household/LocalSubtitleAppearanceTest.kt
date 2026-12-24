package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdCaptionHeight
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdCaptionPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class LocalSubtitleAppearanceTest {
    @Test
    fun defaultsPreserveSystemStyleAndStandardBottomPadding() {
        val settings = LocalPresentationSettings()
        assertNull(settings.captionPreset.captionStyle())
        assertEquals(0.08f, settings.captionHeight.paddingFraction)
    }

    @Test
    fun presetMappingAndHeightAreExplicit() {
        val white = requireNotNull(HouseholdCaptionPreset.WHITE_OUTLINE.captionStyle())
        val yellow = requireNotNull(HouseholdCaptionPreset.YELLOW_OUTLINE.captionStyle())
        val background = requireNotNull(HouseholdCaptionPreset.WHITE_BACKGROUND.captionStyle())
        assertEquals(0xFFFFFFFF.toInt(), white.foregroundColor)
        assertEquals(0xFFFFFF00.toInt(), yellow.foregroundColor)
        assertEquals(0xFF000000.toInt(), yellow.edgeColor)
        assertEquals(CaptionStyleCompat.EDGE_TYPE_OUTLINE, white.edgeType)
        assertEquals(CaptionStyleCompat.EDGE_TYPE_OUTLINE, yellow.edgeType)
        assertEquals(CaptionStyleCompat.EDGE_TYPE_NONE, background.edgeType)
        assertEquals(0xCC000000.toInt(), background.backgroundColor)
        assertTrue(HouseholdCaptionHeight.NORMAL.paddingFraction < HouseholdCaptionHeight.RAISED.paddingFraction)
        assertTrue(HouseholdCaptionHeight.RAISED.paddingFraction < HouseholdCaptionHeight.HIGH.paddingFraction)
    }
}
