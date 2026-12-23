package dev.jdtech.jellyfin.film.presentation.home

import dev.jdtech.jellyfin.domain.catalog.model.Item
import dev.jdtech.jellyfin.domain.catalog.model.Library

sealed interface HomeAction {
    data class OnItemClick(val item: Item) : HomeAction

    data class OnLibraryClick(val library: Library) : HomeAction

    data object OnRetryClick : HomeAction

    data object OnSearchClick : HomeAction

    data object OnSettingsClick : HomeAction

    data object OnManageServers : HomeAction
}
