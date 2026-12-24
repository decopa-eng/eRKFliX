package dev.jdtech.jellyfin.core.presentation.household

import androidx.annotation.OptIn
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi

/** Prefer a real Turkish language tag, never infer dubbing or translation. */
@OptIn(UnstableApi::class)
internal fun localTurkishSubtitlePreference(
    current: TrackSelectionParameters,
    hasExplicitSidecar: Boolean,
): TrackSelectionParameters =
    if (hasExplicitSidecar) current
    else current.buildUpon().setPreferredTextLanguage("tr").build()
