package dev.jdtech.jellyfin.player.local.archive

import android.content.Context
import android.net.Uri
import java.io.FileNotFoundException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.function.BooleanSupplier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Internal application bridge for manual ZIP/SRT, not a player or provider integration.
 * The caller must already hold access to the content URI. The selection callback
 * may suspend, must return a choice from this exact session (or null to cancel),
 * and must not retain the choices for later use. Switch to Main for UI work.
 * Blocking ContentResolver reads are not guaranteed to be interruptible.
 */
internal class AndroidZipSubtitleImport(context: Context) {
    private val app = context.applicationContext

    suspend fun read(
        uri: Uri,
        encoding: ManualZipSubtitleSession.Encoding,
        runtimeMs: Long,
        select: suspend (List<ManualZipSubtitleSession.Choice>) -> ManualZipSubtitleSession.Choice?,
    ): ManualZipSubtitleSession.Subtitle? = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank()) { "Content URI required" }
        val job = checkNotNull(currentCoroutineContext()[Job])
        job.ensureActive()
        // Dedicated root: never share the existing plain subtitle cache or delete its contents.
        val root = app.cacheDir.toPath().resolve(ROOT_NAME)
        try {
            Files.createDirectory(root, PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR))
        } catch (_: FileAlreadyExistsException) {
            // The session's owner verifies directory type, permissions and inventory.
        }
        job.ensureActive()
        val input = app.contentResolver.openInputStream(uri) ?: throw FileNotFoundException("Archive unavailable")
        // open owns input even on failure; no cancellation gap between acquiring it and transfer.
        ManualZipSubtitleSession.open(root, input, BooleanSupplier { !job.isActive }).use { session ->
            job.ensureActive()
            val choice = select(session.choices) ?: return@withContext null
            job.ensureActive()
            val result = session.read(choice, encoding, runtimeMs, BooleanSupplier { !job.isActive })
            job.ensureActive()
            result
        }
    }

    private companion object {
        const val ROOT_NAME = "erkvision-manual-zip-v1"
    }
}
