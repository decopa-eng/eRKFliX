package dev.jdtech.jellyfin.ce.presentation.settings

import android.content.Context
import dev.jdtech.jellyfin.settings.domain.AppCaches
import dev.jdtech.jellyfin.settings.presentation.settings.CacheSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.CastBuild
import dev.jdtech.jellyfin.settings.presentation.settings.DetailPagesSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.DownloadSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.InterfaceSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.LanguageSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.MpvSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.NetworkSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.PermissionsSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.PlayerSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.SettingsPage
import dev.jdtech.jellyfin.settings.presentation.settings.SettingsPageViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.SettingsTree
import dev.jdtech.jellyfin.settings.presentation.settings.SettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.SubtitleStyleSettingsViewModel
import kotlinx.coroutines.Dispatchers

/** The view model the settings screens pick for [path], as `settingsPageViewModel` does there. */
internal fun settingsPageViewModel(
    context: Context,
    tree: SettingsTree,
    path: List<Int>,
    castBuild: CastBuild = CastBuild.None,
    appCaches: AppCaches = AppCaches.None,
): SettingsPageViewModel =
    when (SettingsPage.of(path)) {
        SettingsPage.ROOT -> SettingsViewModel(tree)
        SettingsPage.LANGUAGE -> LanguageSettingsViewModel(tree)
        SettingsPage.INTERFACE -> InterfaceSettingsViewModel(context, tree)
        SettingsPage.DETAIL_PAGES -> DetailPagesSettingsViewModel(tree)
        SettingsPage.PLAYER -> PlayerSettingsViewModel(context, tree, castBuild)
        SettingsPage.SUBTITLE_STYLE -> SubtitleStyleSettingsViewModel(tree)
        SettingsPage.MPV -> MpvSettingsViewModel(tree)
        SettingsPage.DOWNLOADS -> DownloadSettingsViewModel(context, tree, Dispatchers.Unconfined)
        SettingsPage.NETWORK -> NetworkSettingsViewModel(tree)
        SettingsPage.CACHE -> CacheSettingsViewModel(tree, appCaches)
        SettingsPage.PERMISSIONS -> PermissionsSettingsViewModel(tree)
    }
