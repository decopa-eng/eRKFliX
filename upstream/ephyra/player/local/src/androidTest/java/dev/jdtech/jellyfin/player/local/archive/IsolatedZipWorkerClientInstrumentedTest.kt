package dev.jdtech.jellyfin.player.local.archive

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.Locale
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IsolatedZipWorkerClientInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val client = IsolatedZipWorkerClient(context)
    private suspend fun withRoot(block: suspend (File) -> Unit) {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "worker-client-ci-",
            PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)).toFile()
        // If an assertion fails retain diagnostics rather than deleting under an
        // unconfirmed remote owner. The CI emulator is disposable.
        block(root)
        assertTrue(root.deleteRecursively())
    }
    private fun fd(file: File) = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    @Test
    fun hostCancelsBlockedReaderAndDeletesOnlyProvisionalOutput() = runBlocking {
        withRoot { root ->
            val original = root.resolve("original.srt").apply { writeText("unchanged") }
            val pipe = ParcelFileDescriptor.createPipe()
            try {
                val started = CompletableDeferred<Unit>()
                val task = async {
                    client.execute(ZipWorkerProtocol.COPY, pipe[0], root.toPath(), deadlineMs = 15_000L) {
                        started.complete(Unit)
                    }
                }
                try {
                    withTimeout(10_000L) { started.await() }
                    assertFalse(task.isCompleted)
                    assertEquals(2, root.list()?.size)
                } finally {
                    withTimeout(8_000L) { task.cancelAndJoin() }
                }
                assertTrue(task.isCancelled)
                assertEquals(setOf("original.srt"), root.list()?.toSet())
                assertEquals("unchanged", original.readText())
            } finally {
                pipe[1].close()
            }
            val retry = client.execute(ZipWorkerProtocol.COPY, fd(original), root.toPath())
            assertEquals("unchanged", retry.path.toFile().readText())
        }
    }

    @Test
    fun hostRejectsOversizeAndRemovesPartialOutput() = runBlocking {
        withRoot { root ->
            val input = root.resolve("oversize.bin")
            RandomAccessFile(input, "rw").use { it.setLength(PrivateArchiveStage.LIMIT + 1L) }
            try {
                client.execute(ZipWorkerProtocol.COPY, fd(input), root.toPath())
                fail("Oversize COPY accepted")
            } catch (_: IOException) { }
            assertEquals(setOf(input.name), root.list()?.toSet())
        }
    }

    @Test
    fun hostMeasuresCopyInventoryAndSelectedOutput() = runBlocking {
        withRoot { root ->
            val random = Random(42)
            val expected = buildString {
                for (i in 1..3000) {
                    val h = i / 3600
                    val m = (i / 60) % 60
                    val s = i % 60
                    append(i).append('\n')
                    append(String.format(Locale.ROOT,"%02d:%02d:%02d,000 --> %02d:%02d:%02d,500\n",h,m,s,h,m,s))
                    repeat(350) { append(('a'.code + random.nextInt(26)).toChar()) }
                    append(" İstanbul.\n\n")
                }
            }.trimEnd() + "\n"
            val input = root.resolve("large.zip")
            ZipOutputStream(input.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("large.srt"))
                zip.write(expected.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            assertTrue(expected.toByteArray(Charsets.UTF_8).size > 1024 * 1024)
            val copied = client.execute(ZipWorkerProtocol.COPY, fd(input), root.toPath())
            assertArrayEquals(input.readBytes(), copied.path.toFile().readBytes())
            val inventory = client.execute(ZipWorkerProtocol.INVENTORY, fd(copied.path.toFile()), root.toPath())
            assertEquals(1, inventory.detail)
            val selected = client.execute(ZipWorkerProtocol.EXTRACT, fd(copied.path.toFile()),
                root.toPath(), index = 0, name = "large.srt")
            assertEquals(3000, selected.detail)
            assertEquals(expected, selected.path.toFile().readText())
            for ((phase, output) in listOf("COPY" to copied, "INVENTORY" to inventory, "EXTRACT" to selected)) {
                val m = output.metrics
                assertTrue(m.elapsedMs >= 0 && m.cpuMs >= 0 && m.pssBeforeKiB > 0 && m.pssAfterKiB > 0)
                assertEquals(output.path.toFile().length(), m.outputBytes)
                android.util.Log.i("ErkZipMetrics", "ZIP_METRIC phase=$phase elapsedMs=${m.elapsedMs} cpuMs=${m.cpuMs} pssBeforeKiB=${m.pssBeforeKiB} pssAfterKiB=${m.pssAfterKiB} outputBytes=${m.outputBytes}")
            }
        }
    }
}
