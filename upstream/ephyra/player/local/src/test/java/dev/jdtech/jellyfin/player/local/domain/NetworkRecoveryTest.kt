package dev.jdtech.jellyfin.player.local.domain

import androidx.media3.common.PlaybackException
import dev.jdtech.jellyfin.player.local.domain.NetworkRecovery.Check
import dev.jdtech.jellyfin.player.local.domain.NetworkRecovery.OnError
import dev.jdtech.jellyfin.player.local.mapping.NETWORK_ERROR_CODES
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * #450: after the network came back, ExoPlayer stayed stopped until Play was pressed. The player
 * now waits for the network after a network error and loads again by itself, for ten minutes.
 */
class NetworkRecoveryTest {

    private var now = 0L
    private val recovery = NetworkRecovery(NETWORK_ERROR_CODES) { now }

    private val connectionFailed = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED

    @Test
    fun `a network error on a loaded item waits for the network`() {
        assertEquals(OnError.WAIT, recovery.onError(connectionFailed, "a", canPrepare = true))
        assertTrue(recovery.isWaiting)
        assertEquals(Check.RETRY, recovery.check("a"))
    }

    @Test
    fun `a timeout is a network error too`() {
        val timeout = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        assertEquals(OnError.WAIT, recovery.onError(timeout, "a", canPrepare = true))
    }

    @Test
    fun `other errors show the error`() {
        for (code in
            listOf(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            )) {
            assertEquals(OnError.SHOW_ERROR, recovery.onError(code, "a", canPrepare = true))
            assertFalse(recovery.isWaiting)
        }
    }

    @Test
    fun `nothing loaded shows the error`() {
        assertEquals(
            OnError.SHOW_ERROR,
            recovery.onError(connectionFailed, null, canPrepare = true),
        )
    }

    @Test
    fun `a player that cannot load again (mpv) shows the error`() {
        assertEquals(
            OnError.SHOW_ERROR,
            recovery.onError(connectionFailed, "a", canPrepare = false),
        )
        assertEquals(Check.STOPPED, recovery.check("a"))
    }

    @Test
    fun `a failed retry keeps waiting from the first error`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        now = 5 * 60_000L
        assertEquals(
            OnError.KEEP_WAITING,
            recovery.onError(connectionFailed, "a", canPrepare = true),
        )
        now = NetworkRecovery.GIVE_UP_MS - 1
        assertEquals(Check.RETRY, recovery.check("a"))
    }

    @Test
    fun `after ten minutes it gives up`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        now = NetworkRecovery.GIVE_UP_MS
        assertEquals(Check.GIVE_UP, recovery.check("a"))
        assertFalse(recovery.isWaiting)
        assertEquals(Check.STOPPED, recovery.check("a"))
    }

    @Test
    fun `a retry failing after ten minutes gives up`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        now = NetworkRecovery.GIVE_UP_MS + 1
        assertEquals(OnError.GIVE_UP, recovery.onError(connectionFailed, "a", canPrepare = true))
        assertFalse(recovery.isWaiting)
    }

    @Test
    fun `another error while waiting ends the wait and is shown`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        assertEquals(
            OnError.GIVE_UP,
            recovery.onError(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                "a",
                canPrepare = true,
            ),
        )
        assertFalse(recovery.isWaiting)
    }

    @Test
    fun `nothing loads again after the item changed`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        assertEquals(Check.STOPPED, recovery.check("b"))
        assertFalse(recovery.isWaiting)
        assertEquals(Check.STOPPED, recovery.check("a"))
    }

    @Test
    fun `nothing loads again after playback picked up or the player closed`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        recovery.stop()
        assertEquals(Check.STOPPED, recovery.check("a"))
    }

    @Test
    fun `a network error on a new item starts a new wait`() {
        recovery.onError(connectionFailed, "a", canPrepare = true)
        now = 9 * 60_000L
        assertEquals(OnError.WAIT, recovery.onError(connectionFailed, "b", canPrepare = true))
        now = 9 * 60_000L + NetworkRecovery.GIVE_UP_MS - 1
        assertEquals(Check.RETRY, recovery.check("b"))
    }

    @Test
    fun `timer and network callbacks share one retry interval`() {
        recovery.onError(connectionFailed, "a", true)
        assertEquals(Check.RETRY, recovery.check("a"))
        repeat(100) {
            assertEquals(OnError.KEEP_WAITING, recovery.onError(connectionFailed, "a", true))
            assertEquals(Check.WAIT, recovery.check("a"))
        }
        now = NetworkRecovery.RETRY_INTERVAL_MS - 1
        assertEquals(Check.WAIT, recovery.check("a"))
        now++
        assertEquals(Check.RETRY, recovery.check("a"))
        assertEquals(Check.WAIT, recovery.check("a"))
    }

    @Test
    fun `offline or busy checks do not consume the first eligible retry`() {
        recovery.onError(connectionFailed, "a", true)
        assertEquals(Check.WAIT, recovery.check("a", readyToRetry = false))
        now = 1
        assertEquals(Check.RETRY, recovery.check("a"))
        now += NetworkRecovery.RETRY_INTERVAL_MS
        assertEquals(Check.WAIT, recovery.check("a", readyToRetry = false))
        assertEquals(Check.RETRY, recovery.check("a"))
    }

    @Test
    fun `deadline holds even when not eligible and callbacks are frequent`() {
        recovery.onError(connectionFailed, "a", true)
        var attempts = 0
        for (time in 0L until NetworkRecovery.GIVE_UP_MS step 100L) {
            now = time
            if (recovery.check("a") == Check.RETRY) attempts++
        }
        assertEquals(40, attempts)
        now = NetworkRecovery.GIVE_UP_MS
        assertEquals(Check.GIVE_UP, recovery.check("a", readyToRetry = false))
        assertEquals(Check.STOPPED, recovery.check("a"))
    }

    @Test
    fun `new item or ended wait receives a fresh interval without stale reservation`() {
        recovery.onError(connectionFailed, "a", true)
        assertEquals(Check.RETRY, recovery.check("a"))
        assertEquals(OnError.WAIT, recovery.onError(connectionFailed, "b", true))
        assertEquals(Check.RETRY, recovery.check("b"))
        recovery.stop()
        assertEquals(OnError.WAIT, recovery.onError(connectionFailed, "b", true))
        assertEquals(Check.RETRY, recovery.check("b"))
    }
}
