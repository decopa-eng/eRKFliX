package dev.jdtech.jellyfin.core.presentation.theme

import androidx.compose.ui.graphics.Color

/** eRKVISION brand accents used by poster scrims, focus and ambient highlights. */
data object EphyraColor {
    /** Restrained champagne halo on phone: primary at 45 % alpha. */
    val glow = Color(0x73D8BB83)
    /** Slightly stronger gold halo on TV for long-distance focus visibility. */
    val glowTv = Color(0x8CD8BB83)
    /** Platinum text and icon highlight. */
    val pale = Color(0xFFE6E4E0)
    /** Keep artwork readable without washing out dark cinematography. */
    val scrimOverArtTop = Color(0x1A000000)
    val scrimOverArtBottom = Color(0xB3000000)
}
