package dev.jdtech.jellyfin.player.local.mapping

import androidx.media3.common.PlaybackException

/**
 * CE (#450): media3's error codes of a lost connection, the ones `NetworkRecovery` waits for the
 * network on. They were the rule's own set until #970 (step 18) moved them here, so the rule
 * imports no media3 (R27).
 */
val NETWORK_ERROR_CODES: Set<Int> =
    setOf(
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    )
