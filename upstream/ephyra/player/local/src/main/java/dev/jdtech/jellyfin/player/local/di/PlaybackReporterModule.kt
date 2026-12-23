package dev.jdtech.jellyfin.player.local.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.application.playback.port.PlaybackReports
import dev.jdtech.jellyfin.application.playback.service.PlaybackEvents
import dev.jdtech.jellyfin.application.playback.service.PlaybackReporter
import dev.jdtech.jellyfin.utils.TimberAppLog
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** A [CoroutineScope] that lives as long as the application and is never cancelled. */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

/** CE (#765): the [PlaybackReporter] of each player, and the scope its reports outlive it in. */
@Module
@InstallIn(SingletonComponent::class)
object PlaybackReporterModule {
    /**
     * In place of `GlobalScope`: no parent, never cancelled, and a failure of one coroutine does
     * not cancel the others.
     */
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob())

    /**
     * Not scoped: each player gets its own, with the state of its own reports. Step 13 of #970: the
     * service is in `application`, which has no Hilt, so its dispatcher and its log are passed
     * here. The log keeps the tag the lines had in debug builds before the move.
     */
    @Provides
    fun providePlaybackReporter(
        reports: PlaybackReports,
        playbackEvents: PlaybackEvents,
        @ApplicationScope reportScope: CoroutineScope,
    ): PlaybackReporter =
        PlaybackReporter(
            reports,
            playbackEvents,
            reportScope,
            Dispatchers.IO,
            TimberAppLog("PlaybackReporter"),
        )
}
