package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable

@Serializable
enum class HouseholdAspect { FIT, ZOOM, STRETCH }

@Serializable
enum class HouseholdSubtitleSize { SMALL, NORMAL, LARGE }

/** Portable user preferences, not hardware capabilities or audio-output policy. */
@Serializable
data class HouseholdPresentation(
    val aspect: HouseholdAspect = HouseholdAspect.FIT,
    val subtitleSize: HouseholdSubtitleSize = HouseholdSubtitleSize.NORMAL,
)
