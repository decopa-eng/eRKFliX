package dev.jdtech.jellyfin.player.local.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.player.local.AndroidPlayerDevice
import dev.jdtech.jellyfin.player.local.AndroidPlayerTexts
import dev.jdtech.jellyfin.player.local.PlayerDevice
import dev.jdtech.jellyfin.player.local.PlayerTexts
import dev.jdtech.jellyfin.player.local.presentation.AndroidPlayerMediaSessions
import dev.jdtech.jellyfin.player.local.presentation.PlayerMediaSessions

/** #969: what the player's view models ask Android for, in place of a `Context`. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerPlatformModule {
    @Binds abstract fun bindPlayerTexts(impl: AndroidPlayerTexts): PlayerTexts

    @Binds
    abstract fun bindPlayerMediaSessions(impl: AndroidPlayerMediaSessions): PlayerMediaSessions

    @Binds abstract fun bindPlayerDevice(impl: AndroidPlayerDevice): PlayerDevice
}
