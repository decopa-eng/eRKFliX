package dev.jdtech.jellyfin.core.presentation.household

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Exclusive, process-held ownership of one manual ZIP playback directory.
 * Marker registry is separate from ordinary local subtitle roots. Only exact
 * marked UUID roots and known bounded files may be recovered after obtaining
 * the cross-process lock. Never sweep plain subtitle sessions.
 *
 * Failed player release, unjoined derived writer, or failed cleanup retains
 * the lock and marker for process lifetime. Reopen after actual process death,
 * not a UI restart. Caller must not delete the owned directory independently.
 */
internal class ZipPlaybackRootLease private constructor(
    private val registry: Path,
    private val marker: Path,
    val directory: Path,
    private val channel: FileChannel,
    private val lock: FileLock,
) {
    private var closing = false
    private var writers = 0
    private var drained: CompletableDeferred<Unit>? = null
    private var finished = false

    private fun beginWriter() = synchronized(this) {
        if (closing || finished) throw IOException("ZIP playback owner closing")
        writers++
    }
    private fun endWriter() = synchronized(this) {
        check(writers > 0)
        if (--writers == 0) drained?.complete(Unit)
    }
    suspend fun <T> withWriter(block: suspend () -> T): T {
        beginWriter()
        return try { block() } finally { endWriter() }
    }

    suspend fun finish(playerReleased: Boolean): Boolean {
        val waiting = synchronized(this) {
            check(!closing && !finished)
            closing = true
            if (writers == 0) null else CompletableDeferred<Unit>().also { drained = it }
        }
        if (!playerReleased || (waiting != null && withTimeoutOrNull(5_000L) { waiting.await(); true } != true)) {
            retain(this)
            return false
        }
        return try {
            // The original owner and every admitted derived writer are done.
            for (path in plan(directory)) Files.deleteIfExists(path)
            Files.delete(marker)
            closeLock()
            synchronized(this) { finished = true }
            true
        } catch (_: Exception) {
            // Fail closed; a partially cleaned but still marked root can be
            // recovered by the next process. Never release uncertain ownership.
            retain(this)
            false
        }
    }

    private fun closeLock() {
        try { lock.release() } finally {
            try { channel.close() } finally {
                if (!channel.isOpen) unclaim(registry)
            }
        }
    }

    companion object {
        private val DIR = PosixFilePermissions.fromString("rwx------")
        private val FILE = PosixFilePermissions.fromString("rw-------")
        private val UUID_NAME = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val SIDECAR = Regex("archive-srt-[0-9]{1,20}\\.srt")
        private val DRIFT_PENDING = Regex("\\.drift-[0-9]{1,20}\\.pending")
        private val derived = setOf("erkvision-drift-corrected.srt", "erkvision-translated-tr.srt",
            "erkvision-translated-tr.pending")
        private val translationAssets = setOf("model.tflite", "source.spm", "vocab.json", "config.json")
        private const val MAX_MARKERS = 6
        private const val MAX_ROOT_BYTES = 64L * 1024 * 1024
        private const val MAX_TEXT_BYTES = 4L * 1024 * 1024
        private val claimed = mutableSetOf<Path>()
        private val retained = mutableSetOf<ZipPlaybackRootLease>()

        @Synchronized private fun claim(path: Path) {
            if (!claimed.add(path)) throw IOException("ZIP playback owner busy")
        }
        @Synchronized private fun unclaim(path: Path) { claimed.remove(path) }
        @Synchronized private fun retain(lease: ZipPlaybackRootLease) { retained.add(lease) }

        private fun need(value: Boolean, message: String) {
            if (!value) throw IOException(message)
        }

        private fun ensureDirectory(path: Path, requirePrivate: Boolean) {
            try { Files.createDirectory(path, PosixFilePermissions.asFileAttribute(DIR)) }
            catch (_: FileAlreadyExistsException) { }
            need(Files.isDirectory(path, NOFOLLOW_LINKS), "ZIP directory type")
            if (requirePrivate) need(Files.getPosixFilePermissions(path, NOFOLLOW_LINKS) == DIR, "ZIP directory mode")
        }

        private fun emptyPrivateFile(path: Path) {
            need(Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                Files.getPosixFilePermissions(path, NOFOLLOW_LINKS) == FILE &&
                Files.size(path) == 0L, "ZIP marker or lock")
        }

        /** Validate complete bounded inventory before deleting anything. */
        private fun plan(root: Path): List<Path> {
            if (!Files.exists(root, NOFOLLOW_LINKS)) return emptyList()
            need(Files.isDirectory(root, NOFOLLOW_LINKS) &&
                Files.getPosixFilePermissions(root, NOFOLLOW_LINKS) == DIR, "ZIP playback root mode")
            val paths = mutableListOf<Path>()
            var total = 0L
            fun file(path: Path, limit: Long) {
                need(Files.isRegularFile(path, NOFOLLOW_LINKS), "ZIP recovery file type")
                val size = Files.size(path)
                need(size in 0..limit && size <= MAX_ROOT_BYTES - total, "ZIP recovery extent")
                total += size
                paths.add(path)
            }
            Files.newDirectoryStream(root).use { entries ->
                var count = 0
                for (entry in entries) {
                    need(++count <= 8, "ZIP recovery entry count")
                    val name = entry.fileName.toString()
                    if (name == "translation-work") {
                        need(Files.isDirectory(entry, NOFOLLOW_LINKS), "ZIP translation work type")
                        Files.newDirectoryStream(entry).use { work ->
                            var assets = 0
                            for (asset in work) {
                                val assetName = asset.fileName.toString()
                                need(++assets <= 4 && assetName in translationAssets, "Unknown ZIP translation asset")
                                file(asset, if (assetName == "model.tflite") 20144264L else MAX_TEXT_BYTES)
                            }
                        }
                        paths.add(entry)
                    } else {
                        need(SIDECAR.matches(name) || DRIFT_PENDING.matches(name) || name in derived,
                            "Unknown ZIP playback file")
                        file(entry, MAX_TEXT_BYTES)
                    }
                }
            }
            paths.add(root)
            return paths
        }

        private fun recover(registry: Path, playbackParent: Path) {
            val markers = mutableListOf<Pair<Path, List<Path>>>()
            Files.newDirectoryStream(registry).use { entries ->
                for (marker in entries) {
                    val name = marker.fileName.toString()
                    emptyPrivateFile(marker)
                    if (name == "owner.lock") continue
                    need(name.startsWith("lease-") && UUID_NAME.matches(name.removePrefix("lease-")) &&
                        markers.size < MAX_MARKERS, "Unknown ZIP lease marker")
                    val root = playbackParent.resolve(name.removePrefix("lease-"))
                    markers.add(marker to plan(root))
                }
            }
            // No deletion until every marker and its entire root has qualified.
            for ((marker, paths) in markers) {
                for (path in paths) Files.deleteIfExists(path)
                Files.delete(marker)
            }
        }

        fun open(cacheDir: Path, requested: Path): ZipPlaybackRootLease {
            val cache = cacheDir.toRealPath()
            val playback = cache.resolve("erkvision-local-subtitles")
            val registry = cache.resolve("erkvision-zip-playback-owners-v1")
            val id = requested.fileName.toString()
            need(UUID_NAME.matches(id), "ZIP playback identity")
            need(requested.parent.toFile().canonicalFile.toPath() == playback, "ZIP playback parent")
            ensureDirectory(playback, false)
            ensureDirectory(registry, true)
            claim(registry)
            var channel: FileChannel? = null
            var transferred = false
            try {
                val lockPath = registry.resolve("owner.lock")
                try { Files.createFile(lockPath, PosixFilePermissions.asFileAttribute(FILE)) }
                catch (_: FileAlreadyExistsException) { }
                emptyPrivateFile(lockPath)
                val opened = FileChannel.open(lockPath, StandardOpenOption.WRITE, NOFOLLOW_LINKS)
                channel = opened
                val lock = opened.tryLock() ?: throw IOException("ZIP playback owner busy")
                recover(registry, playback)
                val directory = playback.resolve(id)
                need(!Files.exists(directory, NOFOLLOW_LINKS), "ZIP playback root already exists")
                val marker = registry.resolve("lease-$id")
                Files.createFile(marker, PosixFilePermissions.asFileAttribute(FILE))
                // Marker precedes directory. A crash here leaves an empty marker
                // recoverable by the next process. Never reuse a plain root.
                Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(DIR))
                val lease = ZipPlaybackRootLease(registry, marker, directory, opened, lock)
                transferred = true
                return lease
            } finally {
                if (!transferred) {
                    try { channel?.close() } finally {
                        if (channel == null || !channel.isOpen) unclaim(registry)
                    }
                }
            }
        }
    }
}
