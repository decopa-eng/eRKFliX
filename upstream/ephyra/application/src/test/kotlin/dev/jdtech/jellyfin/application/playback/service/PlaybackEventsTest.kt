package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.domain.common.model.toItemId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class PlaybackEventsTest {
    private val first = "first".toItemId()
    private val second = "second".toItemId()
    private val third = "third".toItemId()
    private val events = PlaybackEvents()

    @Test
    fun `moving back keeps the next download protected until the player closes`() {
        events.onQueuedDownloads(setOf(first, second))
        events.onPlaying(second)
        events.onPlaying(first)
        events.onStopped(second)

        assertTrue(events.holdsDownload(first))
        assertTrue(events.holdsDownload(second))
        assertFalse(events.holdsDownload(third))

        events.onPlaying(null)

        assertEquals(emptySet(), events.queuedDownloadIds.value)
        assertFalse(events.holdsDownload(first))
        assertFalse(events.holdsDownload(second))
    }

    @Test
    fun `replacing the playlist retains previous downloads until release`() {
        val ids = mutableSetOf(first, second)
        events.onQueuedDownloads(ids)
        ids.clear()
        assertTrue(events.holdsDownload(second))

        events.onQueuedDownloads(setOf(third))

        assertTrue(events.holdsDownload(first))
        assertTrue(events.holdsDownload(second))
        assertTrue(events.holdsDownload(third))

        events.onQueuedDownloads(emptySet())
        assertEquals(setOf(first, second, third), events.queuedDownloadIds.value)
        events.onPlaying(null)
        assertEquals(emptySet(), events.queuedDownloadIds.value)
    }
}
