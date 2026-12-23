package dev.jdtech.jellyfin.database

import androidx.room3.useReaderConnection
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/** Shares the result of opening Room with the launcher and background workers for this process. */
@Singleton
class ServerDatabaseStartup @Inject constructor(private val database: ServerDatabase) {
    private val lock = Mutex()
    private var opened: Boolean? = null

    suspend fun canOpen(): Boolean = lock.withLock { opened ?: open().also { opened = it } }

    private suspend fun open(): Boolean =
        try {
            database.useReaderConnection { true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Could not open the servers database")
            false
        }
}
