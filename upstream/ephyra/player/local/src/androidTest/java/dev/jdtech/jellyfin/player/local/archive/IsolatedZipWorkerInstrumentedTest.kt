package dev.jdtech.jellyfin.player.local.archive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IsolatedZipWorkerInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private data class Event(val what: Int, val id: Int, val detail: Int)
    private class Session(private val context: Context) : AutoCloseable {
        private val thread = HandlerThread("zip-test-replies").apply { start() }
        private val events = LinkedBlockingQueue<Event>()
        private val ready = CountDownLatch(1)
        val died = CountDownLatch(1)
        @Volatile private var service: IBinder? = null
        private val reply = Messenger(Handler(thread.looper) {
            events.add(Event(it.what, it.arg1, it.arg2)); true
        })
        private val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = binder
                binder.linkToDeath({ died.countDown() }, 0)
                ready.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) { /* not a death oracle */ }
        }
        private var bound = false
        init {
            try {
                bound = context.bindService(Intent(context, IsolatedZipWorkerService::class.java),
                    connection, Context.BIND_AUTO_CREATE)
                assertTrue(bound)
                assertTrue("worker connection", ready.await(15, TimeUnit.SECONDS))
            } catch (e: Throwable) {
                close()
                throw e
            }
        }
        fun send(operation: Int, id: Int, input: ParcelFileDescriptor, output: File,
                 deadline: Long = 10_000L, index: Int = -1, name: String = "",
                 outputMode: Int = ParcelFileDescriptor.MODE_WRITE_ONLY) {
            check(output.createNewFile())
            ParcelFileDescriptor.open(output, outputMode).use { target ->
                val msg = Message.obtain(null, operation, id, 0).apply {
                    replyTo = reply
                    data = Bundle().apply {
                        putParcelable("input", input)
                        putParcelable("output", target)
                        putLong("deadlineMs", deadline)
                        putInt("index", index)
                        putString("name", name)
                        putString("encoding", "AUTO")
                        putLong("runtimeMs", 2000)
                    }
                }
                Messenger(requireNotNull(service)).send(msg)
            }
        }
        fun expect(what: Int, id: Int): Int {
            val event = requireNotNull(events.poll(15, TimeUnit.SECONDS)) { "worker response missing" }
            assertEquals(id, event.id)
            assertEquals(what, event.what)
            return event.detail
        }
        fun started(id: Int) {
            assertNotEquals(Process.myUid(), expect(ZipWorkerProtocol.STARTED, id))
        }
        fun cancel(id: Int) {
            Messenger(requireNotNull(service)).send(Message.obtain(null, ZipWorkerProtocol.CANCEL, id, 0).apply {
                replyTo = reply
            })
        }
        fun noResult(ms: Long) = assertNull(events.poll(ms, TimeUnit.MILLISECONDS))
        override fun close() {
            if (bound) context.unbindService(connection)
            thread.quitSafely()
        }
    }

    private fun fixture(root: File): File = root.resolve("input.zip").apply {
        ZipOutputStream(outputStream()).use { zip ->
            listOf("first.srt" to "1\n00:00:01,000 --> 00:00:02,000\nWRONG\n",
                "second.srt" to TEXT).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }
    private fun <T> withRoot(block: (File) -> T): T {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "isolated-zip-ci-").toFile()
        try { return block(root) } finally { assertTrue(root.deleteRecursively()) }
    }
    private fun request(session: Session, operation: Int, id: Int, input: File, output: File,
                        index: Int = -1, name: String = ""): Int {
        ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use {
            session.send(operation, id, it, output, index = index, name = name)
        }
        session.started(id)
        return session.expect(ZipWorkerProtocol.COMPLETE, id)
    }
    @Test
    fun isolatedCopyInventoryAndExactSelectedSubtitle() = withRoot { root ->
        val input = fixture(root)
        Session(context).use { session ->
            val staged = root.resolve("stage.zip")
            assertEquals(input.length().toInt(), request(session, ZipWorkerProtocol.COPY, 1, input, staged))
            assertArrayEquals(input.readBytes(), staged.readBytes())
            val inventory = root.resolve("inventory.bin")
            assertEquals(2, request(session, ZipWorkerProtocol.INVENTORY, 2, staged, inventory))
            DataInputStream(inventory.inputStream()).use {
                assertEquals(2, it.readInt())
                assertEquals(0, it.readInt()); assertEquals("first.srt", it.readUTF())
                assertEquals(1, it.readInt()); assertEquals("second.srt", it.readUTF())
                assertEquals(-1, it.read())
            }
            val selected = root.resolve("result.srt")
            assertEquals(1, request(session, ZipWorkerProtocol.EXTRACT, 3, staged, selected, 1, "second.srt"))
            assertEquals(TEXT, selected.readText())
        }
    }

    @Test
    fun rejectsReadWriteInputAndOutputBeforeStartedThenRecovers() = withRoot { root ->
        val input = fixture(root)
        Session(context).use { session ->
            val badInput = root.resolve("bad-input")
            ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_WRITE).use {
                session.send(ZipWorkerProtocol.COPY, 1, it, badInput)
            }
            assertEquals(93000, session.expect(ZipWorkerProtocol.REJECTED, 1))
            assertEquals(0L, badInput.length())
            val badOutput = root.resolve("bad-output")
            ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use {
                session.send(ZipWorkerProtocol.COPY, 2, it, badOutput,
                    outputMode = ParcelFileDescriptor.MODE_READ_WRITE)
            }
            assertEquals(103000, session.expect(ZipWorkerProtocol.REJECTED, 2))
            assertEquals(0L, badOutput.length())
            val copy = root.resolve("valid-copy")
            assertEquals(input.length().toInt(), request(session, ZipWorkerProtocol.COPY, 3, input, copy))
            assertArrayEquals(input.readBytes(), copy.readBytes())
        }
    }

    private fun blocked(explicit: Boolean) = withRoot { root ->
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            Session(context).use { session ->
                val output = root.resolve("partial")
                session.send(ZipWorkerProtocol.COPY, 1, pipe[0], output, if (explicit) 10_000 else 1_500)
                session.started(1)
                session.noResult(250)
                // Writer remains open, supplies no bytes. The worker is blocked
                // in provider-like pipe read, not a cooperative polling loop.
                val start = android.os.SystemClock.elapsedRealtime()
                if (explicit) session.cancel(1)
                assertTrue("actual remote Binder death not observed", session.died.await(5, TimeUnit.SECONDS))
                assertTrue(android.os.SystemClock.elapsedRealtime() - start < 5_000)
                session.noResult(100)
                assertEquals(0L, output.length())
            }
        } finally {
            pipe[0].close(); pipe[1].close()
        }
        // A new independent worker must accept a fresh request after death.
        Session(context).use { session ->
            val input = fixture(root)
            val copy = root.resolve("retry.zip")
            assertEquals(input.length().toInt(), request(session, ZipWorkerProtocol.COPY, 2, input, copy))
            assertArrayEquals(input.readBytes(), copy.readBytes())
        }
    }
    @Test fun explicitCancellationKillsBlockedIsolatedReader() = blocked(true)
    @Test fun deadlineKillsBlockedIsolatedReader() = blocked(false)

    private companion object {
        const val TEXT = "1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n"
    }
}
