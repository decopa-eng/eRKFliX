package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.MediaSourceId

/**
 * One stream of an item as [PlaybackReporter] reports it: what the player's item (`PlayerItem` in
 * `player/core`) carries that a report needs, in types of our own (step 13 of #970).
 *
 * @property mediaSourceId the version the stream plays, which every report names (#909).
 * @property playSessionId the server's play session of a transcode, `null` without one (#728).
 * @property transcoded whether the stream is the server's transcode (#599).
 * @property startPositionMs where playback was asked to start, kept as the stop's position until
 *   the player knows the item's duration (#461).
 */
data class ReportedStream(
    val itemId: ItemId,
    val mediaSourceId: MediaSourceId,
    val playSessionId: String?,
    val transcoded: Boolean,
    val startPositionMs: Long,
)
