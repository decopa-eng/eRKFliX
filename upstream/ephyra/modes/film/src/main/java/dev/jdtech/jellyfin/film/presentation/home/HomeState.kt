package dev.jdtech.jellyfin.film.presentation.home

import dev.jdtech.jellyfin.domain.common.model.UserId
import dev.jdtech.jellyfin.domain.common.model.ServerId
import dev.jdtech.jellyfin.domain.server.model.Server
import dev.jdtech.jellyfin.domain.server.model.User
import dev.jdtech.jellyfin.models.HomeItem

data class HomeState(
    val server: Server? = null,
    val user: User? = null,
    val suggestionsSection: HomeItem.Suggestions? = null,
    val resumeSection: HomeItem.Section? = null,
    val nextUpSection: HomeItem.Section? = null,
    val views: List<HomeItem.ViewItem> = emptyList(),
    // CE (#142): see HomeRowsOrder.kt.
    val rowOrder: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val error: Exception? = null,
    /**
     * CE (#608): the cards of Continue Watching and Next Up show the episode's own image instead of
     * the series' or movie's thumb.
     */
    val useEpisodeImages: Boolean = false,
    /**
     * CE (#1054): the rows are the downloads: the store answered them because the server is away.
     * Rows of the store and rows of the server are never on screen together.
     */
    val downloadsOnly: Boolean = false,
) {
    val isEmpty: Boolean
        get() =
            suggestionsSection == null &&
                resumeSection == null &&
                nextUpSection == null &&
                views.isEmpty()

    /** Without any row, as before a load: for a load that failed, and between the two sources. */
    fun withoutRows(): HomeState =
        copy(
            suggestionsSection = null,
            resumeSection = null,
            nextUpSection = null,
            views = emptyList(),
            downloadsOnly = false,
        )

    /**
     * CE (#1054): the state a row the server answered goes on. The downloads leave when the first
     * one arrives, so they do not sit between the server's rows while the rest loads.
     */
    fun forServerRows(): HomeState = if (downloadsOnly) withoutRows() else this

    /**
     * CE (#810): what Home may show while [userId] is signed in. The client switches user before
     * Home is back on screen, and the ViewModel hears of it from Room a moment later: until then
     * the rows and avatar are the previous user's, so none of them shows, only the server and an
     * empty, loading Home. Null [userId] (no session at hand, as in previews) shows everything.
     */
    fun shownTo(userId: UserId?): HomeState =
        if (userId == null || user == null || user.id == userId) {
            this
        } else {
            HomeState(server = server, useEpisodeImages = useEpisodeImages)
        }
}

/** Only rows from this load's exact account may be saved under its cache key. */
internal fun HomeState.cacheSnapshotFor(serverId: ServerId, userId: UserId): HomeState? =
    takeIf { !it.downloadsOnly && it.server?.id == serverId &&
        it.user?.id == userId && it.user?.serverId == serverId }
