package dev.jdtech.jellyfin.core.presentation.household

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ZipPlaybackRootLeaseTest {
    private val dirMode = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val fileMode = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
    private val first = "00000000-0000-4000-8000-000000000001"
    private val second = "00000000-0000-4000-8000-000000000002"
    private val third = "00000000-0000-4000-8000-000000000003"
    private fun parent(cache: Path) = cache.resolve("erkvision-local-subtitles")
    private fun registry(cache: Path) = cache.resolve("erkvision-zip-playback-owners-v1")
    private fun root(cache: Path, id: String) = parent(cache).resolve(id)
    private fun orphan(cache: Path, id: String): Path {
        Files.createDirectories(parent(cache))
        Files.createDirectories(registry(cache), dirMode)
        Files.createFile(registry(cache).resolve("lease-$id"), fileMode)
        return Files.createDirectory(root(cache,id), dirMode)
    }

    @Test fun recoversOnlyMarkedRootsAndLeavesPlainSession(): Unit = runBlocking {
        val cache = Files.createTempDirectory("zip-recover-")
        try {
            val old = orphan(cache,first)
            Files.write(old.resolve("archive-srt-123.srt"),byteArrayOf(1))
            val work=Files.createDirectory(old.resolve("translation-work"))
            Files.write(work.resolve("model.tflite"),byteArrayOf(2))
            val plain=Files.createDirectory(root(cache,second))
            Files.write(plain.resolve("original.srt"),byteArrayOf(3))
            val lease=ZipPlaybackRootLease.open(cache,root(cache,third))
            assertFalse(Files.exists(old))
            assertTrue(Files.exists(plain.resolve("original.srt")))
            Files.write(lease.directory.resolve("archive-srt-123.srt"),byteArrayOf(4))
            assertTrue(lease.finish(true))
            assertFalse(Files.exists(lease.directory))
            assertEquals(setOf("owner.lock"),registry(cache).toFile().list()?.toSet())
        } finally { cache.toFile().deleteRecursively() }
    }

    @Test fun rejectsUnknownOrSymlinkBeforeDeletingOtherOrphan() {
        val cache=Files.createTempDirectory("zip-recover-")
        try {
            val good=orphan(cache,first)
            val keep=Files.write(good.resolve("archive-srt-123.srt"),byteArrayOf(1))
            val bad=orphan(cache,second)
            val outside=Files.write(cache.resolve("outside"),byteArrayOf(2))
            Files.createSymbolicLink(bad.resolve("archive-srt-456.srt"),outside)
            assertFailsWith<IOException>{ ZipPlaybackRootLease.open(cache,root(cache,third)) }
            assertTrue(Files.exists(keep))
            assertTrue(Files.exists(outside))
        } finally { cache.toFile().deleteRecursively() }
    }

    @Test fun successfulReleaseWaitsForAdmittedDerivedWriter(): Unit = runBlocking {
        val cache=Files.createTempDirectory("zip-recover-")
        try {
            val lease=ZipPlaybackRootLease.open(cache,root(cache,first))
            val entered=CompletableDeferred<Unit>()
            val done=CompletableDeferred<Unit>()
            val writer=launch { lease.withWriter {
                entered.complete(Unit)
                done.await()
                Files.write(lease.directory.resolve("erkvision-translated-tr.srt"),byteArrayOf(1))
            }}
            entered.await()
            val close=async { lease.finish(true) }
            kotlinx.coroutines.yield()
            assertFalse(close.isCompleted)
            assertTrue(Files.exists(lease.directory))
            done.complete(Unit)
            writer.join()
            assertTrue(close.await())
            assertFalse(Files.exists(lease.directory))
        } finally { cache.toFile().deleteRecursively() }
    }

    @Test fun unsuccessfulPlayerReleaseRetainsLeaseAndRefusesNewOwner(): Unit = runBlocking {
        val cache=Files.createTempDirectory("zip-retained-")
        // Intentionally retain the owner, exactly as production must after a
        // failed release. The disposable JVM exits after this test suite.
        val lease=ZipPlaybackRootLease.open(cache,root(cache,first))
        val original=Files.write(lease.directory.resolve("archive-srt-123.srt"),byteArrayOf(1))
        assertFalse(lease.finish(false))
        assertTrue(Files.exists(original))
        assertFailsWith<IOException>{ ZipPlaybackRootLease.open(cache,root(cache,second)) }
        assertFailsWith<IOException>{ lease.withWriter { Unit } }
        Unit
    }
}
