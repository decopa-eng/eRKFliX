package dev.jdtech.jellyfin.player.local.archive

import android.content.Context
import android.net.Uri
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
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

    /**
     * The caller owns a unique existing 0700 playback-session directory, and
     * must serialize its lifetime. current must be thread-safe and reflect
     * the captured media/profile/selection generation. No attachment here.
     * On successful return the caller owns the sidecar; otherwise delete only
     * our opaque output, including cancellation during the dispatcher handoff.
     */
    suspend fun prepare(
        uri: Uri,
        playbackRoot: File,
        encoding: ManualZipSubtitleSession.Encoding,
        runtimeMs: Long,
        current: BooleanSupplier,
        select: suspend (List<ManualZipSubtitleSession.Choice>) -> ManualZipSubtitleSession.Choice?,
    ): ExternalSubtitle? {
        val output = AtomicReference<Path?>(null)
        var delivered = false
        fun requireCurrent() {
            if (!current.asBoolean) throw CancellationException("Subtitle session no longer current")
        }
        try {
            currentCoroutineContext().ensureActive()
            requireCurrent()
            val result = withContext(Dispatchers.IO) {
                val job = checkNotNull(currentCoroutineContext()[Job])
                PrivateArchiveStage.privateDirectory(playbackRoot.toPath())
                requireCurrent()
                // Experimental integration branch: no fallback to the former
                // blocking in-process archive reader on a worker failure.
                val text = IsolatedZipImport(app).readText(uri, encoding, runtimeMs) { choices ->
                    requireCurrent()
                    select(choices).also { requireCurrent() }
                } ?: return@withContext null
                job.ensureActive()
                requireCurrent()
                val file = VerifiedSrtSidecar.writeText(playbackRoot.toPath(), text, BooleanSupplier {
                    job.isActive && current.asBoolean
                })
                output.set(file)
                job.ensureActive()
                requireCurrent()
                ExternalSubtitle(
                    title = "",
                    language = "",
                    uri = Uri.fromFile(file.toFile()),
                    mimeType = "application/x-subrip",
                )
            }
            // withContext has a prompt-cancellation return boundary: the file
            // is recorded before leaving IO so failed handoff cannot leak it.
            currentCoroutineContext().ensureActive()
            requireCurrent()
            delivered = true
            return result
        } finally {
            if (!delivered) withContext(NonCancellable + Dispatchers.IO) {
                output.get()?.let { Files.deleteIfExists(it) }
            }
        }
    }

    private companion object {
        const val ROOT_NAME = "erkvision-manual-zip-v1"
    }
}
