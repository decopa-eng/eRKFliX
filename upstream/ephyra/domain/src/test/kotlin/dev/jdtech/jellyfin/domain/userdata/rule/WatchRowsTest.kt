package dev.jdtech.jellyfin.domain.userdata.rule

import dev.jdtech.jellyfin.domain.userdata.model.PlayState
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * CE (#1054): which downloads Continue Watching and Next Up hold while the server is away. The
 * store in `data` reads the rows and asks these rules; `StoredHomeRowsTest` there checks the two
 * together.
 */
class WatchRowsTest {
    private val states = mutableMapOf<String, PlayState>()

    private fun state(
        item: String,
        played: Boolean = false,
        positionTicks: Long = 0L,
        lastPlayedMillis: Long? = null,
    ) {
        states[item] = PlayState(played, favorite = false, positionTicks, lastPlayedMillis)
    }

    private fun continueWatching(vararg items: String) =
        WatchRows.continueWatching(items.toList()) { states[it] }

    private fun nextUp(vararg shows: List<String>) = WatchRows.nextUp(shows.toList()) { states[it] }

    @Test
    fun `a position to resume from is one past the start`() {
        val state = PlayState(false, false, positionTicks = 0L, lastPlayedMillis = 1L)
        assertFalse(state.hasResumePosition)
        assertTrue(state.copy(positionTicks = 1L).hasResumePosition)
    }

    @Test
    fun `continue watching holds what has a resume position, the last played first`() {
        state("older", positionTicks = 10L, lastPlayedMillis = 1_000L)
        state("newer", positionTicks = 10L, lastPlayedMillis = 2_000L)
        state("undated", positionTicks = 10L)
        state("finished", played = true, lastPlayedMillis = 3_000L)
        state("untouched")

        assertEquals(
            listOf("newer", "older", "undated"),
            continueWatching("older", "finished", "undated", "never seen", "newer", "untouched"),
        )
    }

    @Test
    fun `an unfinished rewatch is still in continue watching`() {
        state("rewatch", played = true, positionTicks = 10L)

        assertEquals(listOf("rewatch"), continueWatching("rewatch"))
    }

    @Test
    fun `next up is the episode after the last played one`() {
        state("e1", played = true)
        state("e2", played = true)

        assertEquals(listOf("e3"), nextUp(listOf("e1", "e2", "e3", "e4")))
    }

    @Test
    fun `next up follows the last played episode, not the first gap`() {
        // Watched out of order: e3 is the last one played, so e4 is next, not e2.
        state("e1", played = true)
        state("e3", played = true)

        assertEquals(listOf("e4"), nextUp(listOf("e1", "e2", "e3", "e4")))
    }

    @Test
    fun `next up is the first episode of a show that was never watched`() {
        assertEquals(listOf("e1"), nextUp(listOf("e1", "e2")))
    }

    @Test
    fun `a show whose last episode is played has no next up`() {
        state("e2", played = true)

        assertEquals(emptyList(), nextUp(listOf("e1", "e2")))
        assertEquals(emptyList(), nextUp(emptyList()))
    }

    @Test
    fun `an episode that was started is left to continue watching`() {
        state("e1", played = true)
        state("e2", positionTicks = 10L)

        assertEquals(emptyList(), nextUp(listOf("e1", "e2", "e3")))
        assertEquals(listOf("e2"), continueWatching("e1", "e2", "e3"))
    }

    @Test
    fun `the show watched last comes first, shows never watched keep their order`() {
        state("a1", played = true, lastPlayedMillis = 1_000L)
        state("c1", played = true, lastPlayedMillis = 2_000L)

        assertEquals(
            listOf("c2", "a2", "b1", "d1"),
            nextUp(listOf("a1", "a2"), listOf("b1"), listOf("c1", "c2"), listOf("d1")),
        )
    }
}
