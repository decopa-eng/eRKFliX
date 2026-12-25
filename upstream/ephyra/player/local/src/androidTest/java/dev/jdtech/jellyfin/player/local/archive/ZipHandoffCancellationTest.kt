package dev.jdtech.jellyfin.player.local.archive

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BooleanSupplier
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only deterministic control of the IO-to-caller result handoff. */
@RunWith(AndroidJUnit4::class)
class ZipHandoffCancellationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val importer = AndroidZipSubtitleImport(context)
    private val fixture = File(context.cacheDir, Api28ArchiveFixtureProvider.FILE_NAME)
    private val uri = Api28ArchiveFixtureProvider.FIXTURE
    private val stage = File(context.cacheDir, "erkvision-manual-zip-v1")

    private class PausedCaller : CoroutineDispatcher() {
        val queue = LinkedBlockingQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.add(block)
        }
    }

    private suspend fun scenario(cancelJob: Boolean) {
        assertTrue(Build.VERSION.SDK_INT in setOf(28, 29, 35))
        assertEquals("dev.jdtech.jellyfin.player.local.test", context.packageName)
        val info = requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!, 0))
        assertEquals(context.packageName, info.packageName)
        assertFalse(info.exported)
        assertFalse(fixture.exists())
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "handoff-ci-",
            PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)).toFile()
        val dispatcher = PausedCaller()
        val parent = SupervisorJob()
        val current = AtomicBoolean(true)
        val delivered = AtomicBoolean(false)
        try {
            ZipOutputStream(fixture.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("episode2.srt"))
                out.write(TEXT.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
            val task = CoroutineScope(parent + dispatcher).async(start = CoroutineStart.UNDISPATCHED) {
                importer.prepare(uri, root, ManualZipSubtitleSession.Encoding.AUTO, 2000,
                    BooleanSupplier { current.get() }) { choices ->
                    assertEquals(listOf("episode2.srt"), choices.map { it.name })
                    choices.single()
                }.also { delivered.set(true) }
            }
            var held: Runnable? = null
            var invalidated = false
            try {
                // Start UNDISPATCHED, then hold the actual IO return continuation.
                // No artificial hook in the production implementation.
                held = requireNotNull(dispatcher.queue.poll(30, TimeUnit.SECONDS)) {
                    "No caller continuation arrived after IO preparation"
                }
                assertFalse(task.isCompleted)
                assertFalse(delivered.get())
                val output = requireNotNull(root.listFiles()).single()
                assertTrue(output.name.startsWith("archive-srt-") && output.name.endsWith(".srt"))
                assertEquals(TEXT, output.readText())
                assertEquals(PrivateArchiveStage.FILE, Files.getPosixFilePermissions(output.toPath()))
                assertEquals(setOf("owner.lock"), stage.list()?.toSet())
                // Only after verifying a fully written file, invalidate the return.
                if (cancelJob) task.cancel() else current.set(false)
                val continuation = checkNotNull(held)
                held = null
                continuation.run()
                invalidated = true
            } finally {
                // Drain even on assertion failure; do not delete under a live task.
                if (!invalidated) task.cancel()
                held?.run()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
                while (!task.isCompleted && System.nanoTime() < deadline) {
                    dispatcher.queue.poll(200, TimeUnit.MILLISECONDS)?.run()
                }
                check(task.isCompleted) { "Handoff cleanup failed to complete" }
            }
            try {
                task.await()
                fail("Invalidated handoff returned a subtitle")
            } catch (_: CancellationException) {
                assertFalse(delivered.get())
            }
            assertTrue("Published file leaked after rejected handoff", root.list()?.isEmpty() == true)
            assertEquals(setOf("owner.lock"), stage.list()?.toSet())
            // Check the lease remains usable; a valid new request is unaffected.
            current.set(true)
            val retry = requireNotNull(importer.prepare(uri, root, ManualZipSubtitleSession.Encoding.AUTO,
                2000, BooleanSupplier { true }) { it.single() })
            assertEquals(TEXT, File(requireNotNull(retry.uri.path)).readText())
            assertEquals(setOf("owner.lock"), stage.list()?.toSet())
        } finally {
            parent.cancel()
            // Disposable fixture only. If cleanup timed out, retain diagnostics
            // rather than removing a file still owned by a running task.
            if (parent.isCompleted) {
                assertTrue(fixture.delete())
                assertTrue(root.deleteRecursively())
            }
        }
    }

    @Test fun cancelledCallerAfterWrittenSidecar() = runBlocking { scenario(true) }
    @Test fun staleGenerationAfterWrittenSidecar() = runBlocking { scenario(false) }

    private companion object {
        const val TEXT = "1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n"
    }
}
