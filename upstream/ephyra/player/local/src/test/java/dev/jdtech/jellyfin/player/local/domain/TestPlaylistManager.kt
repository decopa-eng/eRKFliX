package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.playback.port.SeriesTrackPreferences
import dev.jdtech.jellyfin.application.playback.service.ResolvePlayback
import dev.jdtech.jellyfin.domain.playback.model.QualityNetwork
import dev.jdtech.jellyfin.testing.FakeNetworkConnectivity
import dev.jdtech.jellyfin.testing.FakePlayerSettings
import dev.jdtech.jellyfin.testing.FakeRoles

/** The roles of the repository a [PlaylistManager] takes, with those of its [ResolvePlayback]. */
internal val PLAYLIST_ROLES =
    arrayOf(ItemCatalog::class, SeriesTrackPreferences::class, PlaybackMedia::class)

/**
 * A [PlaylistManager] over [repository], a fake of [PLAYLIST_ROLES], that resolves playback with
 * [settings] (#766).
 */
internal fun playlistManager(
    repository: FakeRoles,
    settings: FakePlayerSettings = FakePlayerSettings(),
) = playlistManager(repository.role(), repository.role(), repository.role(), settings)

/** A [PlaylistManager] over the roles it takes (#967). */
internal fun playlistManager(
    catalog: ItemCatalog,
    trackPreferences: SeriesTrackPreferences,
    media: PlaybackMedia,
    settings: FakePlayerSettings = FakePlayerSettings(),
) = PlaylistManager(catalog, trackPreferences, resolvePlayback(media, settings))

/** A phone's [ResolvePlayback] over [media] and [settings], on [network] (#970). */
internal fun resolvePlayback(
    media: PlaybackMedia,
    settings: FakePlayerSettings = FakePlayerSettings(),
    network: QualityNetwork = QualityNetwork.WIFI,
) = ResolvePlayback(media, settings, FakeNetworkConnectivity(network), qualityPerNetwork = true)
