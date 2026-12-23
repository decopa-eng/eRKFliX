package dev.jdtech.jellyfin.domain.userdata.rule

import dev.jdtech.jellyfin.domain.userdata.model.PlayState

/**
 * CE (#1054): what Continue Watching and Next Up hold, told from the play states alone. The server
 * answers these rows from its own catalog; while it is away the store answers them from the
 * downloads with the rules here, so they are written once and not in a query or a ViewModel.
 *
 * [state] gives the play state of an item for the user the row is for, null when there is none
 * (never played, never marked).
 */
object WatchRows {
    /** The [items] with a position to resume from, the one played last first. */
    fun <T> continueWatching(items: List<T>, state: (T) -> PlayState?): List<T> =
        items
            .mapNotNull { item -> state(item)?.takeIf { it.hasResumePosition }?.let { item to it } }
            .sortedByDescending { (_, played) -> played.lastPlayedMillis ?: Long.MIN_VALUE }
            .map { (item, _) -> item }

    /**
     * The episode to watch next of each of [shows], whose episodes are in watching order: the one
     * after the last played one, or the first when none is played. A show has none when its last
     * episode is played, and none when the next one has a resume position: that episode is in
     * [continueWatching]. The show watched last comes first; shows never watched keep their order,
     * after those.
     */
    fun <T> nextUp(shows: List<List<T>>, state: (T) -> PlayState?): List<T> =
        shows
            .mapNotNull { episodes ->
                val next = nextEpisode(episodes, state) ?: return@mapNotNull null
                val watched = episodes.mapNotNull { state(it)?.lastPlayedMillis }.maxOrNull()
                next to (watched ?: Long.MIN_VALUE)
            }
            .sortedByDescending { (_, watched) -> watched }
            .map { (next, _) -> next }

    private fun <T> nextEpisode(episodes: List<T>, state: (T) -> PlayState?): T? {
        // -1 when none is played, so the first one is next.
        val lastPlayed = episodes.indexOfLast { state(it)?.played == true }
        val next = episodes.getOrNull(lastPlayed + 1) ?: return null
        return next.takeUnless { state(it)?.hasResumePosition == true }
    }
}
