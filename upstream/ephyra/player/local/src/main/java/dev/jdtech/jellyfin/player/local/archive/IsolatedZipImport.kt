package dev.jdtech.jellyfin.player.local.archive

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Isolated manual ZIP preparation, using the same private stage owner and
 * bounded sidecar writer as the cooperative reference implementation.
 * No provider URI or app path crosses the worker Binder protocol.
 */
internal class IsolatedZipImport(context: Context) {
    private val app = context.applicationContext
    private val client = IsolatedZipWorkerClient(app)

    // CancellationSignal is best effort: a provider may ignore it. Never block
    // the caller on the provider or cancellation Binder transaction. Keep one
    // outstanding acquisition at most, and close a late descriptor.
    private suspend fun acquire(uri: Uri): ParcelFileDescriptor {
        val received = AtomicReference<ParcelFileDescriptor?>(null)
        var delivered = false
        try {
            val fd = withTimeoutOrNull(5_000L) {
                val opened = suspendCancellableCoroutine<ParcelFileDescriptor> { continuation ->
                    if (cancelPending.get() || !acquiring.compareAndSet(false, true)) {
                        continuation.resumeWithException(IOException("Document acquisition busy"))
                        return@suspendCancellableCoroutine
                    }
                    val signal = CancellationSignal()
                    continuation.invokeOnCancellation {
                        // Cancellation may itself block in an uncooperative
                        // provider; a separate bounded executor owns that call.
                        if (cancelPending.compareAndSet(false, true)) {
                            canceller.execute {
                                try { signal.cancel() } finally { cancelPending.set(false) }
                            }
                        }
                    }
                    opener.execute {
                        try {
                            val value = app.contentResolver.openFileDescriptor(uri, "r", signal)
                                ?: throw FileNotFoundException("Document unavailable")
                            continuation.resume(value) { _, late, _ -> runCatching { late.close() } }
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        } finally {
                            acquiring.set(false)
                        }
                    }
                }
                received.set(opened)
                opened
            } ?: throw IOException("Document acquisition timed out")
            currentCoroutineContext().ensureActive()
            delivered = true
            return fd
        } finally {
            if (!delivered) received.get()?.let { runCatching { it.close() } }
        }
    }

    private suspend fun execute(
        operation: Int, input: ParcelFileDescriptor, stage: Path,
        index: Int = -1, name: String = "",
        encoding: ManualZipSubtitleSession.Encoding = ManualZipSubtitleSession.Encoding.AUTO,
        runtimeMs: Long = 0L,
    ): IsolatedZipWorkerClient.Output {
        try {
            return client.execute(operation, input, stage, deadlineMs = 15_000L,
                index = index, name = name, encoding = encoding, runtimeMs = runtimeMs)
        } catch (e: TimeoutCancellationException) {
            // A worker deadline is a rejected subtitle, not a user cancellation.
            currentCoroutineContext().ensureActive()
            throw IOException("Archive worker timed out", e)
        }
    }

    private fun fd(path: Path) = ParcelFileDescriptor.open(path.toFile(), ParcelFileDescriptor.MODE_READ_ONLY)

    private suspend fun digest(path: Path): ByteArray {
        require(Files.isRegularFile(path, NOFOLLOW_LINKS))
        require(Files.getPosixFilePermissions(path, NOFOLLOW_LINKS) == PrivateArchiveStage.FILE)
        val expected = Files.size(path)
        require(expected in 22L..PrivateArchiveStage.LIMIT.toLong())
        val hash = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(PrivateArchiveStage.CHUNK)
        var read = 0L
        try {
            Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    require(n in 1..buf.size && n <= expected-read)
                    read += n
                    hash.update(buf,0,n)
                }
            }
            require(read == expected && Files.size(path) == expected)
            return hash.digest()
        } finally { buf.fill(0) }
    }

    private fun inventory(result: IsolatedZipWorkerClient.Output): List<ManualZipSubtitleSession.Choice> {
        require(result.detail in 1..512)
        val choices = ArrayList<ManualZipSubtitleSession.Choice>()
        val keys = HashSet<String>()
        DataInputStream(Files.newInputStream(result.path, NOFOLLOW_LINKS)).use { data ->
            require(data.readInt() == result.detail)
            var previous = -1
            repeat(result.detail) {
                val index = data.readInt()
                require(index in 0..511 && index > previous)
                previous = index
                val name = data.readUTF()
                val bytes = name.toByteArray(Charsets.UTF_8)
                require(bytes.size in 1..512)
                // Reuse the exact existing archive-name policy, not a weaker
                // independent string check in the host.
                require(BoundedZip32.name(bytes,0,bytes.size,0x800) == name)
                require(name.lowercase(Locale.ROOT).endsWith(".srt"))
                require(keys.add(BoundedZip32.identity(name)))
                choices.add(ManualZipSubtitleSession.Choice(index,name))
            }
            require(data.read() == -1)
        }
        return Collections.unmodifiableList(choices)
    }

    suspend fun readText(
        uri: Uri, encoding: ManualZipSubtitleSession.Encoding, runtimeMs: Long,
        select: suspend (List<ManualZipSubtitleSession.Choice>) -> ManualZipSubtitleSession.Choice?,
    ): String? = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        require(runtimeMs in 0L..360000000L)
        if (client.isQuarantined()) throw IOException("Archive worker quarantined")
        val root = app.cacheDir.toPath().resolve("erkvision-manual-zip-v1")
        try { Files.createDirectory(root, PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)) }
        catch (_: FileAlreadyExistsException) { }
        val owner = ArchiveStageOwner.Owner.openWorker(root)
        try {
            val stage = owner.createWorkerStage()
            val copied = execute(ZipWorkerProtocol.COPY, acquire(uri), stage)
            require(copied.detail.toLong() == copied.metrics.outputBytes)
            val archive = stage.resolve("archive.bin")
            Files.move(copied.path, archive)
            val hash = digest(archive)
            val indexed = execute(ZipWorkerProtocol.INVENTORY, fd(archive), stage)
            val choices = inventory(indexed)
            Files.delete(indexed.path)
            currentCoroutineContext().ensureActive()
            val chosen = select(choices) ?: return@withContext null
            require(choices.any { it === chosen })
            currentCoroutineContext().ensureActive()
            require(MessageDigest.isEqual(hash,digest(archive)))
            val extracted = execute(ZipWorkerProtocol.EXTRACT, fd(archive), stage,
                chosen.index,chosen.name,encoding,runtimeMs)
            require(MessageDigest.isEqual(hash,digest(archive)))
            // The isolated parser is not the publication authority. Verify
            // strict plain normalized UTF-8 and cue count again in the host.
            val size = Files.size(extracted.path)
            require(size in 1L..VerifiedSrtSidecar.MAX_NORMALIZED_BYTES.toLong())
            val bytes = ByteArray(size.toInt())
            val text = try {
                DataInputStream(Files.newInputStream(extracted.path, NOFOLLOW_LINKS)).use {
                    it.readFully(bytes)
                    require(it.read() == -1)
                }
                val normalized = StrictSrt.normalize(bytes, StrictSrt.Encoding.AUTO)
                val encoded = normalized.toByteArray(Charsets.UTF_8)
                try { require(encoded.contentEquals(bytes)) } finally { encoded.fill(0) }
                require(StrictSrt.validate(normalized,runtimeMs) == extracted.detail)
                normalized
            } finally { bytes.fill(0) }
            currentCoroutineContext().ensureActive()
            text
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (client.isQuarantined()) {
                    // Keep a strong owner reference and OS lock: an unconfirmed
                    // remote write must not be swept by another local request.
                    retained.set(owner)
                } else {
                    try { owner.clearWorkerStage() } finally { owner.close() }
                }
            }
        }
    }

    private companion object {
        val acquiring = AtomicBoolean(false)
        val cancelPending = AtomicBoolean(false)
        val opener = Executors.newSingleThreadExecutor()
        val canceller = Executors.newSingleThreadExecutor()
        val retained = AtomicReference<ArchiveStageOwner.Owner?>(null)
    }
}
