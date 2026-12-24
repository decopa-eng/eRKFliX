package dev.jdtech.jellyfin.application.catalog.service

import dev.jdtech.jellyfin.application.playback.service.PlaybackEvents
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.userdata.port.PushedUserData
import dev.jdtech.jellyfin.domain.userdata.port.ServerUserData
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class RemoteUserDataReloadPolicyTest {
    private val events = DataChangeEvents()
    private val observed = ReloadPolicy(events, clock = { 1000L }, observeUserDataPushes = true)
    private val ordinary = ReloadPolicy(events, clock = { 1000L })
    private val id = "10000000-0000-0000-0000-000000000001".toItemId()

    private fun push() = events.onUserDataPushed(mapOf(id to PushedUserData(
        ServerUserData(id, played = false, favorite = true, playbackPositionTicks = 42L, lastPlayedDate = null)
    )))

    @Test
    fun nonemptyPushInvalidatesOnlyOptedInRows() {
        observed.complete(observed.begin())
        ordinary.complete(ordinary.begin())
        push()
        assertEquals(1L, events.userDataPushVersion.value)
        assertEquals(0L, events.version.value)
        assertTrue(observed.shouldReload())
        assertFalse(ordinary.shouldReload())
        observed.complete(observed.begin())
        assertFalse(observed.shouldReload())
    }

    @Test
    fun pushDuringLoadRemainsDue() {
        val token = observed.begin()
        push()
        observed.complete(token)
        assertTrue(observed.shouldReload())
        observed.complete(observed.begin())
        assertFalse(observed.shouldReload())
    }

    @Test
    fun emptyPushDoesNotInvalidateAndLocalChangeDoesNotConsumeRemoteRevision() {
        observed.complete(observed.begin())
        events.onUserDataPushed(emptyMap())
        assertFalse(observed.shouldReload())
        push()
        observed.changedHere()
        assertTrue(observed.shouldReload())
        observed.refreshedHere()
        assertFalse(observed.shouldReload())
    }

    @Test
    fun pendingPlaybackDefersRemoteRefreshUntilStop() {
        observed.complete(observed.begin())
        val playback = PlaybackEvents(events)
        playback.onPlaying(id)
        push()
        assertFalse(observed.shouldReload(stopEventFollows = true))
        playback.onStopped(id)
        assertTrue(observed.shouldReload(stopEventFollows = true))
    }
}
