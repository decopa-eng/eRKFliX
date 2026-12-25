package dev.jdtech.jellyfin.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.jdtech.jellyfin.application.metadata.port.TmdbCredentialStore
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindingRecovery
import dev.jdtech.jellyfin.application.metadata.port.TmdbSessionResources
import dev.jdtech.jellyfin.application.metadata.service.LocalMetadataService
import dev.jdtech.jellyfin.application.metadata.service.TmdbSessionController
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.database.FileLocalMetadataBindings
import dev.jdtech.jellyfin.device.TmdbAndroidTokenVault
import dev.jdtech.jellyfin.device.TmdbArtworkDecoder
import dev.jdtech.jellyfin.core.presentation.household.TmdbUiAccess
import dev.jdtech.jellyfin.metadata.tmdb.TmdbArtworkCache
import dev.jdtech.jellyfin.metadata.tmdb.TmdbArtworkLoader
import dev.jdtech.jellyfin.metadata.tmdb.TmdbCatalog
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ordinary-process composition root only; no network work during injection.
 * Activation stays closed until approved attribution and UI acceptance.
 */
@Module
@InstallIn(SingletonComponent::class)
object TmdbModule {
    @Provides @Singleton
    fun credentials(@ApplicationContext context: Context): TmdbAndroidTokenVault =
        TmdbAndroidTokenVault(context)

    @Provides @Singleton
    fun catalog(vault: TmdbAndroidTokenVault): TmdbCatalog = TmdbCatalog(vault::read)

    @Provides @Singleton
    fun artwork(@ApplicationContext context: Context): TmdbArtworkLoader =
        TmdbArtworkLoader(TmdbArtworkCache(File(context.cacheDir, "erkvision-tmdb-artwork-v1"), System::currentTimeMillis))

    @Provides @Singleton
    fun bindingFile(@ApplicationContext context: Context): FileLocalMetadataBindings =
        FileLocalMetadataBindings(File(context.noBackupFilesDir, "tmdb-bindings-v1.json"))

    @Provides
    fun bindings(file: FileLocalMetadataBindings): LocalMetadataBindings = file

    @Provides
    fun recovery(file: FileLocalMetadataBindings): LocalMetadataBindingRecovery = file

    @Provides @Singleton
    fun selections(profiles: HouseholdProfileService, bindings: LocalMetadataBindings,
        catalog: TmdbCatalog): LocalMetadataService =
        LocalMetadataService(profiles, bindings, catalog)

    @Provides @Singleton
    fun ui(session: TmdbSessionController, selections: LocalMetadataService, artwork: TmdbArtworkLoader): TmdbUiAccess =
        TmdbUiAccess(session, selections) { url ->
            val bytes = artwork.load(url)
            withContext(Dispatchers.IO) { TmdbArtworkDecoder().decode(bytes) }
        }

    @Provides @Singleton
    fun session(selections: LocalMetadataService, vault: TmdbAndroidTokenVault,
        catalog: TmdbCatalog, artwork: TmdbArtworkLoader, recovery: LocalMetadataBindingRecovery): TmdbSessionController =
        TmdbSessionController(selections, object : TmdbCredentialStore {
            override suspend fun read() = withContext(Dispatchers.IO) { vault.read() }
            override suspend fun provision(token: String) = withContext(Dispatchers.IO) { vault.provision(token) }
            override suspend fun revoke() = withContext(Dispatchers.IO) { vault.revoke() }
        }, object : TmdbSessionResources {
            override fun invalidateMetadata() { catalog.clearCache() }
            override fun enableArtwork() { artwork.enable() }
            override suspend fun disableArtwork() { artwork.disable() }
        }, attributionReady = { false }, recovery = recovery)
}
