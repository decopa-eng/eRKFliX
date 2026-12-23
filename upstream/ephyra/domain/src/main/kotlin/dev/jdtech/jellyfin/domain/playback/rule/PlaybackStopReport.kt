package dev.jdtech.jellyfin.domain.playback.rule

import dev.jdtech.jellyfin.domain.common.rule.Ticks

/**
 * The playback stop to send for an item: [positionTicks] for the server, and the [playedPercentage]
 * that decides whether the local database resets, saves or marks it played. A `null` percentage
 * leaves the local database as it is.
 */
data class PlaybackStopReport(val positionTicks: Long, val playedPercentage: Int?)

/**
 * The stop owed for an item left at [positionMs] of [durationMs], or `null` if none is owed.
 * [durationMs] is `null` while the player does not know it.
 *
 * With a known duration the stop carries the position and the percentage played. Before the
 * duration is known (the item was left while it was still loading), a stop is only owed if the
 * start was sent ([startSent]): it then goes out at [positionMs], which is the position playback
 * was asked to start at, and without a percentage, so a saved resume position is kept (#461).
 *
 * [finished] is an item left from its closing outro (#616): the stop goes out at the end of the
 * item, so the server and the local database mark it played wherever the outro started.
 *
 * [clampPercentage] keeps the percentage within 0 to 100. Cast clamps it: a receiver can give a
 * position past the duration it gave. The local player does not (step 14 of #970 kept both as they
 * were).
 */
fun playbackStopReport(
    positionMs: Long,
    durationMs: Long?,
    startSent: Boolean,
    finished: Boolean = false,
    clampPercentage: Boolean = false,
): PlaybackStopReport? {
    if (durationMs != null && durationMs > 0) {
        val reportedMs = if (finished) durationMs else positionMs
        val percentage = reportedMs.div(durationMs.toFloat()).times(100).toInt()
        return PlaybackStopReport(
            positionTicks = Ticks.fromMilliseconds(reportedMs),
            playedPercentage = if (clampPercentage) percentage.coerceIn(0, 100) else percentage,
        )
    }
    if (!startSent) return null
    return PlaybackStopReport(
        positionTicks = Ticks.fromMilliseconds(positionMs),
        playedPercentage = null,
    )
}
