package dev.jdtech.jellyfin.player.local.archive

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.BooleanSupplier

/**
 * Experimental, non-exported isolated worker. The trusted host passes only
 * descriptors and a bounded operation. No URI, app-private path, provider
 * credentials, profile, network access or large Binder payloads.
 *
 * NOT YET connected to AndroidZipSubtitleImport. The host must own staging,
 * validate output, hold leases, confirm Binder death on abort, and implement
 * cancellation of provider descriptor acquisition separately.
 */
internal object ZipWorkerProtocol {
    const val COPY = 1
    const val INVENTORY = 2
    const val EXTRACT = 3
    const val CANCEL = 4
    const val STARTED = 10
    const val COMPLETE = 11
    const val REJECTED = 12
    const val BUSY = 13
    const val MAX_INVENTORY = 1024 * 1024
    const val MAX_DEADLINE_MS = 15_000L
}

class IsolatedZipWorkerService : Service() {
    private class Task(
        val id: Int,
        val caller: Int,
        val reply: Messenger,
        val input: ParcelFileDescriptor,
        val output: ParcelFileDescriptor,
    ) {
        val terminal = AtomicBoolean(false)
        var timer: ScheduledFuture<*>? = null
        lateinit var clientDeath: IBinder.DeathRecipient
    }

    private val active = AtomicReference<Task?>(null)
    private val work = Executors.newSingleThreadExecutor()
    private val clock = Executors.newSingleThreadScheduledExecutor()
    private val incoming = Messenger(Handler(Looper.getMainLooper()) { message ->
        receive(message)
        true
    })

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    private fun tell(reply: Messenger, what: Int, id: Int, detail: Int = 0) {
        reply.send(Message.obtain(null, what, id, detail))
    }

    private fun kill(task: Task) {
        // Keep active non-null while dying; do not admit a second task.
        if (active.get() === task && task.terminal.compareAndSet(false, true)) {
            Process.killProcess(Process.myPid())
        }
    }

    // Diagnostic branch only. No exception message, path, URI, text, user data
    // or stack trace; only fixed operation/stage and exception type/errno.
    private fun rejectLog(operation: Int, phase: String, error: Exception) {
        val errno = (error as? android.system.ErrnoException)?.errno ?: -1
        android.util.Log.i("ErkZipReject", "op=$operation phase=$phase type=${error.javaClass.simpleName} errno=$errno")
    }

    // Diagnostic-only bounded numeric response. Remains REJECTED.
    // No exception strings, user values or filenames cross this response.
    private fun rejectDetail(phase: String, error: Exception): Int {
        val stage = listOf("request_decode","request_admission","request_schedule",
            "stream_open","source_fstat","destination_fstat","source_fcntl",
            "destination_fcntl","source_mode","destination_mode","destination_type",
            "distinct_inode","source_type","started","pss_before","operation",
            "copy_read","copy_write","inventory_descriptor","inventory_parse",
            "extract_descriptor","extract_parse","output_sync","output_extent","pss_after").indexOf(phase) + 1
        val category = when (error) {
            is android.system.ErrnoException -> 1
            is SecurityException -> 2
            is IllegalArgumentException -> 3
            is java.io.IOException -> 4
            is IllegalStateException -> 5
            else -> 9
        }
        val errno = (error as? android.system.ErrnoException)?.errno?.coerceIn(0,255) ?: 0
        return stage * 10000 + category * 1000 + errno
    }

    @Suppress("DEPRECATION")
    private fun receive(message: Message) {
        if (message.what == ZipWorkerProtocol.CANCEL) {
            val task = active.get() ?: return
            if (task.id == message.arg1 && task.caller == message.sendingUid &&
                message.replyTo?.binder == task.reply.binder) kill(task)
            return
        }
        // The service is non-exported. Also authenticate subsequent cancellation
        // against the actual Binder sender and reply endpoint of this request.
        val reply = message.replyTo
        var input: ParcelFileDescriptor? = null
        var output: ParcelFileDescriptor? = null
        var transferred = false
        var phase = "request_decode"
        try {
            val data = message.data
            input = data.getParcelable<ParcelFileDescriptor>("input")
            output = data.getParcelable<ParcelFileDescriptor>("output")
            requireNotNull(reply)
            require(message.arg1 > 0 && message.sendingUid >= 0)
            require(message.what in ZipWorkerProtocol.COPY..ZipWorkerProtocol.EXTRACT)
            val deadline = data.getLong("deadlineMs")
            require(deadline in 1_000L..ZipWorkerProtocol.MAX_DEADLINE_MS)
            val index = data.getInt("index", -1)
            val name = data.getString("name", "")
            val encoding = StrictSrt.Encoding.valueOf(data.getString("encoding", "AUTO"))
            val runtime = data.getLong("runtimeMs", 0)
            require(runtime >= 0)
            if (message.what == ZipWorkerProtocol.EXTRACT) {
                require(index in 0..511 && name.toByteArray(Charsets.UTF_8).size in 1..512)
            }
            phase = "request_admission"
            val task = Task(message.arg1, message.sendingUid, reply,
                requireNotNull(input), requireNotNull(output))
            if (!active.compareAndSet(null, task)) {
                tell(reply, ZipWorkerProtocol.BUSY, message.arg1)
                return
            }
            transferred = true
            task.clientDeath = IBinder.DeathRecipient { kill(task) }
            try {
                task.reply.binder.linkToDeath(task.clientDeath, 0)
                task.timer = clock.schedule({ kill(task) }, deadline, TimeUnit.MILLISECONDS)
                val operation = message.what
                work.execute { execute(task, operation, index, name, encoding, runtime) }
            } catch (e: Exception) {
                rejectLog(message.what, "request_schedule", e)
                // No ambiguous ownership after failed scheduling/client death.
                kill(task)
            }
        } catch (e: Exception) {
            rejectLog(message.what, phase, e)
            if (reply != null) runCatching { tell(reply, ZipWorkerProtocol.REJECTED, message.arg1, rejectDetail(phase,e)) }
        } finally {
            if (!transferred) {
                runCatching { input?.close() }
                runCatching { output?.close() }
            }
        }
    }

    private class DescriptorSource(private val channel: FileChannel) : BoundedZip32.Source {
        private val size = channel.size()
        init { BoundedZip32.require(size in 22L..BoundedZip32.MAX_ARCHIVE.toLong(), "archive size") }
        override fun length(): Long {
            BoundedZip32.require(channel.size() == size, "archive extent changed")
            return size
        }
        override fun read(offset: Long, target: ByteArray, start: Int, count: Int) {
            BoundedZip32.require(offset >= 0 && start >= 0 && count >= 0 &&
                start <= target.size - count && offset <= length() - count, "descriptor read bounds")
            val buffer = ByteBuffer.wrap(target, start, count)
            var position = offset
            while (buffer.hasRemaining()) {
                val n = channel.read(buffer, position)
                BoundedZip32.require(n > 0, "descriptor read progress")
                position += n
            }
        }
    }

    private fun pssKiB(): Int = Debug.MemoryInfo().let {
        Debug.getMemoryInfo(it)
        it.totalPss
    }

    private fun execute(task: Task, operation: Int, index: Int, name: String,
                        encoding: StrictSrt.Encoding, runtime: Long) {
        var code = ZipWorkerProtocol.REJECTED
        var detail = 0
        val startMs = SystemClock.elapsedRealtime()
        val startCpu = Process.getElapsedCpuTime()
        var pssBefore = -1
        var pssAfter = -1
        var outputBytes = -1L
        var phase = "stream_open"
        try {
            ParcelFileDescriptor.AutoCloseInputStream(task.input).use { input ->
                ParcelFileDescriptor.AutoCloseOutputStream(task.output).use { output ->
                    phase = "source_fstat"
                    val sourceStat = Os.fstat(input.fd)
                    phase = "destination_fstat"
                    val destinationStat = Os.fstat(output.fd)
                    phase = "source_fcntl"
                    val sourceFlags = ArchiveDescriptorFlags.get(task.input)
                    phase = "destination_fcntl"
                    val destinationFlags = ArchiveDescriptorFlags.get(task.output)
                    phase = "source_mode"
                    require(sourceFlags and OsConstants.O_ACCMODE == OsConstants.O_RDONLY)
                    phase = "destination_mode"
                    require(destinationFlags and OsConstants.O_ACCMODE == OsConstants.O_WRONLY)
                    phase = "destination_type"
                    require(OsConstants.S_ISREG(destinationStat.st_mode) && destinationStat.st_size == 0L)
                    phase = "distinct_inode"
                    require(sourceStat.st_dev != destinationStat.st_dev || sourceStat.st_ino != destinationStat.st_ino)
                    // For a provider stream COPY accepts a pipe; parsers receive only a
                    // separately staged regular seekable descriptor.
                    phase = "source_type"
                    require(operation == ZipWorkerProtocol.COPY ||
                        OsConstants.S_ISREG(sourceStat.st_mode))
                    val stop = BooleanSupplier { task.terminal.get() }
                    phase = "started"
                    tell(task.reply, ZipWorkerProtocol.STARTED, task.id, Process.myUid())
                    phase = "pss_before"
                    pssBefore = pssKiB()
                    phase = "operation"
                    when (operation) {
                        ZipWorkerProtocol.COPY -> {
                            val buffer = ByteArray(PrivateArchiveStage.CHUNK)
                            try {
                                var total = 0
                                while (true) {
                                    BoundedZip32.checkCancel(stop)
                                    phase = "copy_read"
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    BoundedZip32.require(n in 1..buffer.size &&
                                        n <= BoundedZip32.MAX_ARCHIVE - total, "copy limit")
                                    BoundedZip32.checkCancel(stop)
                                    phase = "copy_write"
                                    output.write(buffer, 0, n)
                                    total += n
                                }
                                BoundedZip32.require(total > 0, "empty archive")
                                detail = total
                            } finally { buffer.fill(0) }
                        }
                        ZipWorkerProtocol.INVENTORY -> {
                            phase = "inventory_descriptor"
                            val source = DescriptorSource(input.channel)
                            phase = "inventory_parse"
                            val entries = BoundedZip32.inspect(source, stop)
                            val visible = entries.withIndex().filter {
                                it.value.size > 0 && it.value.name.endsWith(".srt", ignoreCase = true)
                            }
                            require(visible.isNotEmpty() && visible.size <= 512)
                            // Modified UTF-8 worst case is <= 3 bytes per UTF-16 code
                            // unit. Check the conservative total before writing.
                            require(visible.sumOf { 6L + it.value.name.length * 3L } + 4 <= ZipWorkerProtocol.MAX_INVENTORY)
                            val data = DataOutputStream(output)
                            data.writeInt(visible.size)
                            for ((i, entry) in visible) {
                                BoundedZip32.checkCancel(stop)
                                data.writeInt(i)
                                data.writeUTF(entry.name)
                            }
                            data.flush()
                            detail = visible.size
                        }
                        ZipWorkerProtocol.EXTRACT -> {
                            phase = "extract_descriptor"
                            val source = DescriptorSource(input.channel)
                            phase = "extract_parse"
                            val result = SelectedSrt.read(source, index, name,
                                encoding, runtime, stop)
                            val bytes = result.text.toByteArray(Charsets.UTF_8)
                            try {
                                require(bytes.size in 1..VerifiedSrtSidecar.MAX_NORMALIZED_BYTES)
                                BoundedZip32.checkCancel(stop)
                                output.write(bytes)
                                detail = result.cues
                            } finally { bytes.fill(0) }
                        }
                    }
                    BoundedZip32.checkCancel(stop)
                    phase = "output_sync"
                    output.fd.sync()
                    phase = "output_extent"
                    outputBytes = Os.fstat(output.fd).st_size
                    phase = "pss_after"
                    pssAfter = pssKiB()
                }
            }
            code = ZipWorkerProtocol.COMPLETE
        } catch (e: LinkageError) {
            // Missing platform/native symbols must fail closed, never yield a zero diagnostic.
            detail = rejectDetail(phase, IOException("Descriptor implementation unavailable", e))
            android.util.Log.i("ErkZipReject", "op=$operation phase=$phase linkage=${e.javaClass.simpleName}")
        } catch (e: Exception) {
            detail = rejectDetail(phase,e)
            rejectLog(operation, phase, e)
            // Partial output is private and never published by the worker.
            // The host owns deletion on every non-successful return.
        } finally {
            if (task.terminal.compareAndSet(false, true)) {
                task.timer?.cancel(false)
                runCatching { task.reply.binder.unlinkToDeath(task.clientDeath, 0) }
                active.compareAndSet(task, null)
                runCatching {
                    task.reply.send(Message.obtain(null, code, task.id, detail).apply {
                        if (code == ZipWorkerProtocol.COMPLETE) data = Bundle().apply {
                            putLong("elapsedMs", SystemClock.elapsedRealtime() - startMs)
                            putLong("cpuMs", Process.getElapsedCpuTime() - startCpu)
                            putInt("pssBeforeKiB", pssBefore)
                            putInt("pssAfterKiB", pssAfter)
                            putLong("outputBytes", outputBytes)
                        }
                    })
                }
            }
        }
    }

    override fun onDestroy() {
        active.get()?.let { kill(it) }
        work.shutdownNow()
        clock.shutdownNow()
        super.onDestroy()
    }
}
