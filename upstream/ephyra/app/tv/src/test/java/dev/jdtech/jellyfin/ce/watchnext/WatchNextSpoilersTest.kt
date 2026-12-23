package dev.jdtech.jellyfin.ce.watchnext

import android.app.Application
import dev.jdtech.jellyfin.core.presentation.dummy.dummyEpisode
import dev.jdtech.jellyfin.domain.catalog.model.ItemImages
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** #618: the launcher shows Watch Next outside the app, so "Hide spoilers" reaches it too. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class WatchNextSpoilersTest {
    private val episode =
        dummyEpisode.copy(
            played = false,
            runtimeTicks = 12_000_000_000,
            images =
                ItemImages(
                    primary = "https://server/still",
                    showBackdrop = "https://server/show-backdrop",
                ),
        )

    @Test
    fun `a hidden episode goes without its still, title and overview`() {
        val entry = episode.toWatchNextEntry(WatchNextKind.NEXT, hideSpoilers = true)!!
        assertNull(entry.episodeTitle)
        assertEquals("", entry.description)
        assertEquals(true, entry.posterUri?.startsWith("https://server/show-backdrop"))
        assertEquals(episode.indexNumber, entry.episodeNumber)
    }

    @Test
    fun `a watched episode and the setting off keep everything`() {
        val off = episode.toWatchNextEntry(WatchNextKind.NEXT, hideSpoilers = false)!!
        assertEquals(episode.name, off.episodeTitle)
        assertEquals(true, off.posterUri?.startsWith("https://server/still"))
        val watched =
            episode.copy(played = true).toWatchNextEntry(WatchNextKind.NEXT, hideSpoilers = true)!!
        assertEquals(episode.name, watched.episodeTitle)
    }
}
