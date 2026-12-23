package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.settings.port.MediaSegmentSettings
import dev.jdtech.jellyfin.domain.catalog.model.SegmentType
import dev.jdtech.jellyfin.domain.playback.model.MediaSegmentAction
import dev.jdtech.jellyfin.domain.playback.rule.SegmentTracker
import dev.jdtech.jellyfin.settings.domain.Constants

/**
 * A [SegmentTracker] built from the media segment settings: the action per segment type, how long
 * the skip button shows, the next-episode threshold and the auto-skip mode. The local player and
 * Cast (#851) both build theirs here, so they read the settings the same way.
 */
fun segmentTrackerFrom(settings: MediaSegmentSettings): SegmentTracker =
    SegmentTracker(
        actions =
            settings.actions
                .mapNotNull { (type, value) ->
                    val segmentType =
                        SegmentType.entries.firstOrNull { it.name == type }
                            ?: return@mapNotNull null
                    segmentType to
                        MediaSegmentAction.fromPreferenceValue(
                            value,
                            default = MediaSegmentAction.IGNORE,
                        )
                }
                .toMap(),
        buttonDurationMs = settings.skipButtonDurationSeconds * 1000L,
        nextEpisodeThresholdMs = settings.nextEpisodeThresholdMs,
        autoSkipOnlyInPip = settings.autoSkipMode == Constants.PlayerMediaSegmentsAutoSkip.PIP,
    )
