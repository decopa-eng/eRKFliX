package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ErkHouseholdPaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    @Test
    fun mainTextAndControlPairsMeetNormalTextContrastTarget() {
        val s = ErkHouseholdPalette.scheme
        val pairs = listOf(
            s.onPrimary to s.primary,
            s.onPrimaryContainer to s.primaryContainer,
            s.onSurface to s.surface,
            s.onSurfaceVariant to s.surfaceVariant,
            s.onBackground to s.background,
            s.onSecondary to s.secondary,
            s.onSecondaryContainer to s.secondaryContainer,
            s.onError to s.error,
            s.onErrorContainer to s.errorContainer,
            s.primary to s.surface,
        )
        pairs.forEach { (foreground, background) ->
            assertTrue("Text contrast below 4.5:1", contrast(foreground, background) >= 4.5f)
        }
    }

    @Test
    fun visibleOutlineAndGoldAccentContrastAgainstDarkSurface() {
        val p = ErkHouseholdPalette
        assertTrue(contrast(p.Outline, p.Surface) >= 3f)
        assertTrue(contrast(p.Champagne, p.Obsidian) >= 4.5f)
    }

    @Test
    fun applicationWideBrandPaletteKeepsTextAndAccentContrast() {
        val p = dev.jdtech.jellyfin.core.presentation.theme.ColorDark
        assertTrue(contrast(p.primaryDark, p.surfaceDark) >= 4.5f)
        assertTrue(contrast(p.onPrimaryDark, p.primaryDark) >= 4.5f)
        assertTrue(contrast(p.onSurfaceDark, p.surfaceDark) >= 4.5f)
        assertTrue(contrast(p.onSurfaceVariantDark, p.surfaceVariantDark) >= 4.5f)
        assertTrue(contrast(p.outlineDark, p.surfaceDark) >= 3f)
    }
}
