package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.playback.service.PlaybackEvents
import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toMediaSourceId
import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class QueuedDownloadsTest {
    @Test
    fun `only local downloads are protected including earlier playlist items`() {
        val previous = item("previous", cap = null)
        val current = item("current", cap = 0)
        val next = item("next", cap = null)
        val transcoded = item("transcoded", cap = 1_000_000)
        val events = PlaybackEvents()
        var items by playlistItems(events)

        items = listOf(previous, current, next, transcoded)

        assertEquals(setOf(previous.itemId, next.itemId), events.queuedDownloadIds.value)
        items = listOf(next)
        assertEquals(setOf(previous.itemId, next.itemId), events.queuedDownloadIds.value)
        items = emptyList()
        assertEquals(setOf(previous.itemId, next.itemId), events.queuedDownloadIds.value)
        events.onPlaying(null)
        assertEquals(emptySet(), events.queuedDownloadIds.value)
    }

    @Test
    fun `failed engine installation does not release outgoing downloads`() {
        val outgoing = item("outgoing", cap = null)
        val incoming = item("incoming", cap = null)
        val events = PlaybackEvents()
        var items by playlistItems(events)
        items = listOf(outgoing)

        assertFailsWith<IllegalStateException> {
            items = listOf(incoming)
            // The ViewModel publishes items before setMediaItems or prepare can fail.
            error("engine installation failed")
        }

        assertEquals(setOf(outgoing.itemId, incoming.itemId), events.queuedDownloadIds.value)
        events.onPlaying(null)
        assertEquals(emptySet(), events.queuedDownloadIds.value)
    }

    private fun item(id: String, cap: Int?) =
        PlayerItem(
            name = id,
            itemId = id.toItemId(),
            mediaSourceId = id.toMediaSourceId(),
            playbackPosition = 0L,
            streamCap = cap,
        )
}
