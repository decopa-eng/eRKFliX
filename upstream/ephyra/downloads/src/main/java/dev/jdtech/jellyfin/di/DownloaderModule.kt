package dev.jdtech.jellyfin.di

import android.app.Application
import android.content.Context
import androidx.work.WorkManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.application.catalog.port.ItemCatalog
import dev.jdtech.jellyfin.application.catalog.service.DataChangeEvents
import dev.jdtech.jellyfin.application.device.port.NetworkConnectivity
import dev.jdtech.jellyfin.application.downloads.port.DownloadDeleter
import dev.jdtech.jellyfin.application.downloads.port.DownloadList
import dev.jdtech.jellyfin.application.downloads.port.DownloadMediaStreams
import dev.jdtech.jellyfin.application.downloads.port.DownloadQueuePort
import dev.jdtech.jellyfin.application.downloads.port.DownloadSegmentsAndTrickplay
import dev.jdtech.jellyfin.application.downloads.port.DownloadSettings
import dev.jdtech.jellyfin.application.downloads.port.DownloadSources
import dev.jdtech.jellyfin.application.downloads.port.DownloadUserData
import dev.jdtech.jellyfin.application.downloads.port.DownloadedItemRows
import dev.jdtech.jellyfin.application.downloads.port.Downloader
import dev.jdtech.jellyfin.application.downloads.port.QueuedDownloads
import dev.jdtech.jellyfin.application.downloads.port.SmartDownloadChecker
import dev.jdtech.jellyfin.application.downloads.service.DownloadQueue
import dev.jdtech.jellyfin.application.playback.port.PlaybackMedia
import dev.jdtech.jellyfin.application.server.port.CurrentAccount
import dev.jdtech.jellyfin.application.server.port.CurrentServerId
import dev.jdtech.jellyfin.application.server.port.ServerAvailability
import dev.jdtech.jellyfin.core.presentation.downloader.DownloadFailureNotification
import dev.jdtech.jellyfin.core.presentation.downloader.DownloadPumpStarter
import dev.jdtech.jellyfin.core.presentation.downloader.DownloadQueueTextsImpl
import dev.jdtech.jellyfin.core.presentation.downloader.SmartDownloads
import dev.jdtech.jellyfin.core.presentation.downloader.TimberDownloadQueueLog
import dev.jdtech.jellyfin.utils.DownloaderImpl
import dev.jdtech.jellyfin.utils.download.DownloadTexts
import dev.jdtech.jellyfin.utils.download.MediaDownloadEngine
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object DownloaderModule {
    @Singleton
    @Provides
    fun provideDownloader(
        application: Application,
        downloadList: DownloadList,
        itemRows: DownloadedItemRows,
        downloadSources: DownloadSources,
        downloadStreams: DownloadMediaStreams,
        segmentsAndTrickplay: DownloadSegmentsAndTrickplay,
        downloadUserData: DownloadUserData,
        queuedDownloads: QueuedDownloads,
        catalog: Provider<ItemCatalog>,
        media: Provider<PlaybackMedia>,
        account: Provider<CurrentAccount>,
        settings: DownloadSettings,
        currentServerId: CurrentServerId,
        workManagerProvider: Provider<WorkManager>,
        engine: MediaDownloadEngine,
        dataChanges: DataChangeEvents,
    ): Downloader {
        return DownloaderImpl(
            application,
            downloadList,
            itemRows,
            downloadSources,
            downloadStreams,
            segmentsAndTrickplay,
            downloadUserData,
            queuedDownloads,
            catalog,
            media,
            account,
            settings,
            currentServerId,
            workManagerProvider,
            engine,
            dataChanges,
        )
    }

    /**
     * #970, ADR 0003 step 4: the queue with the real clocks, `Dispatchers.IO` and a scope of its
     * own that lives as long as the app. The tests pass virtual ones instead. Step 6: the queue is
     * a service of `application`, and its Android side is the ports this module implements
     * (`DownloadQueueAndroid.kt`).
     */
    @Singleton
    @Provides
    fun provideDownloadQueue(
        downloader: Downloader,
        settings: DownloadSettings,
        downloadSources: DownloadSources,
        @ApplicationContext context: Context,
        texts: DownloadTexts,
        dataChanges: DataChangeEvents,
        connectivity: NetworkConnectivity,
        serverAvailability: ServerAvailability,
    ): DownloadQueue =
        DownloadQueue(
            downloader = downloader,
            settings = settings,
            downloadSources = downloadSources,
            pump = DownloadPumpStarter(context),
            failureNotice = DownloadFailureNotification(context, texts),
            texts = DownloadQueueTextsImpl(context, texts),
            log = TimberDownloadQueueLog,
            dataChanges = dataChanges,
            connectivity = connectivity,
            serverAvailability = serverAvailability,
            wallClock = System::currentTimeMillis,
            monotonicClock = System::nanoTime,
            io = Dispatchers.IO,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )

    @Provides fun provideDownloadDeleter(downloader: Downloader): DownloadDeleter = downloader

    @Provides fun provideDownloadQueuePort(queue: DownloadQueue): DownloadQueuePort = queue

    @Provides
    fun provideSmartDownloadChecker(smartDownloads: SmartDownloads): SmartDownloadChecker =
        smartDownloads
}
