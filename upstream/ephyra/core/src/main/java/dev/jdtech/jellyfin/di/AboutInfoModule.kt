package dev.jdtech.jellyfin.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.about.AboutInfoReader
import dev.jdtech.jellyfin.about.AboutInfoSource

/** #969: the About screen reads the install and the device through [AboutInfoSource]. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AboutInfoModule {
    @Binds abstract fun bindAboutInfoSource(impl: AboutInfoReader): AboutInfoSource
}
