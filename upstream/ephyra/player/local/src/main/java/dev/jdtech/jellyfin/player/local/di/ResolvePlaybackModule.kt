package dev.jdtech.jellyfin.player.local.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.application.device.port.NetworkConnectivity
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.playback.service.ResolvePlayback
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import dev.jdtech.jellyfin.settings.presentation.enums.AppVariant

/**
 * Step 15 of #970: [ResolvePlayback] is in `application`, which has no Hilt, so it is provided
 * here. Not scoped, as it was with its `@Inject` constructor.
 */
@Module
@InstallIn(SingletonComponent::class)
object ResolvePlaybackModule {
    /** CE (#837): the phone app keeps a cap for mobile data; the TV app has one cap. */
    @Provides
    fun provideResolvePlayback(
        media: PlaybackMedia,
        settings: PlayerSettings,
        connectivity: NetworkConnectivity,
        appVariant: AppVariant,
    ): ResolvePlayback =
        ResolvePlayback(
            media,
            settings,
            connectivity,
            qualityPerNetwork = appVariant == AppVariant.PHONE,
        )
}
