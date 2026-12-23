package dev.jdtech.jellyfin.settings.presentation.settings

import androidx.annotation.StringRes
import dev.jdtech.jellyfin.settings.R

/**
 * The settings pages that are lists of preferences (#969), each with its own view model. A page is
 * named by the string of its row on the page above it, and a route holds the path of those names
 * from the top ([path]); [of] finds the page again.
 */
enum class SettingsPage(@param:StringRes val nameStringResource: Int, val parent: SettingsPage?) {
    ROOT(R.string.title_settings, null),
    LANGUAGE(R.string.settings_category_language, ROOT),
    INTERFACE(R.string.settings_category_interface, ROOT),
    DETAIL_PAGES(R.string.ce_settings_detail_pages, INTERFACE),
    PLAYER(R.string.settings_category_player, ROOT),
    /** TV only: the phone opens its own subtitle style screen instead. */
    SUBTITLE_STYLE(R.string.subtitle_style, PLAYER),
    MPV(R.string.mpv_options, PLAYER),
    DOWNLOADS(R.string.title_download, ROOT),
    NETWORK(R.string.settings_category_network, ROOT),
    CACHE(R.string.settings_category_cache, ROOT),
    PERMISSIONS(R.string.settings_category_permissions, ROOT);

    /** The names from the top page down to this one, as a route holds them. */
    val path: List<Int>
        get() = parent?.let { it.path + nameStringResource } ?: emptyList()

    companion object {
        /**
         * The page at [indexes]: from the top, each name opens the page below it with that name; a
         * name that is no such page is skipped, and the top page's own name ends the walk.
         */
        fun of(indexes: List<Int>): SettingsPage {
            var page = ROOT
            for (index in indexes) {
                if (index == R.string.title_settings) break
                entries
                    .find { it.parent == page && it.nameStringResource == index }
                    ?.let { page = it }
            }
            return page
        }
    }
}
