package dev.jdtech.jellyfin.domain.downloads.rule

/**
 * Decides whether a transfer should be paused given the current network state and the user's
 * metered/roaming allowances. Offline always pauses; metered/roaming pause when the corresponding
 * allowance flag is false.
 *
 * The one network rule of a transfer (ADR 0003, D2 and step 8). The engine, `MediaDownloadEngine`,
 * applies it on every pass of its loop; the queue only checks that the device is online.
 */
fun shouldPauseTransfer(
    isOnline: Boolean,
    isMetered: Boolean,
    isRoaming: Boolean,
    allowMetered: Boolean,
    allowRoaming: Boolean,
): Boolean =
    when {
        !isOnline -> true
        isMetered && !allowMetered -> true
        isRoaming && !allowRoaming -> true
        else -> false
    }
