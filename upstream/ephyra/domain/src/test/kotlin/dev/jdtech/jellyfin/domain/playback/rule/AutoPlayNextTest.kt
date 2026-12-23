package dev.jdtech.jellyfin.domain.playback.rule

import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting.OFF
import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting.ON
import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting.SERVER
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/** Unit tests for [resolveAutoPlayNext] — the "Play next episode automatically" resolution. */
class AutoPlayNextTest {

    @Test
    fun `always overrides the server`() {
        assertTrue(resolveAutoPlayNext(setting = ON, server = true))
        assertTrue(resolveAutoPlayNext(setting = ON, server = false))
        assertTrue(resolveAutoPlayNext(setting = ON, server = null))
    }

    @Test
    fun `never overrides the server`() {
        assertFalse(resolveAutoPlayNext(setting = OFF, server = true))
        assertFalse(resolveAutoPlayNext(setting = OFF, server = false))
        // Offline (no server value): an explicit "Never" is still honoured.
        assertFalse(resolveAutoPlayNext(setting = OFF, server = null))
    }

    @Test
    fun `use server setting follows the server`() {
        assertTrue(resolveAutoPlayNext(setting = SERVER, server = true))
        assertFalse(resolveAutoPlayNext(setting = SERVER, server = false))
    }

    @Test
    fun `use server setting falls back to autoplay when the server value is unknown`() {
        // Offline, or autoPlayNextEpisode failed.
        assertTrue(resolveAutoPlayNext(setting = SERVER, server = null))
    }

    @Test
    fun `the server is only consulted when the preference is not an override`() {
        assertFalse(autoPlayNextFollowsServer(ON))
        assertFalse(autoPlayNextFollowsServer(OFF))
        assertTrue(autoPlayNextFollowsServer(SERVER))
    }
}
