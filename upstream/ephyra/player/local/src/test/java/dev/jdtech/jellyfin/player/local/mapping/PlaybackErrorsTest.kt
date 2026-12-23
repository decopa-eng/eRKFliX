package dev.jdtech.jellyfin.player.local.mapping

import androidx.media3.common.PlaybackException
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/** #970 (step 18): the codes `NetworkRecovery` held itself before R27, unchanged. */
class PlaybackErrorsTest {
    @Test
    fun `a failed connection and a timeout are the network errors`() {
        assertEquals(
            setOf(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            ),
            NETWORK_ERROR_CODES,
        )
    }
}
