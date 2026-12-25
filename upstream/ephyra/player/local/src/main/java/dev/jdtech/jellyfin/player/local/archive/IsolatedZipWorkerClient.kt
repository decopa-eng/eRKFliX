package dev.jdtech.jellyfin.player.local.archive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Host-side isolated worker transport. The caller transfers ownership of the
 * input FD, owns an existing private directory and receives only a completed
 * private output. No URI acquisition, archive lease adoption or player
 * attachment here. Do not publish before independent host validation.
 *
 * A failed/canceled handoff deletes only this request's output after a valid
 * terminal response or remote Binder death. Unconfirmed termination retains
 * the output and quarantines new requests for this application process.
 */
internal class IsolatedZipWorkerClient(context: Context) {
    private val app = context.applicationContext

    data class Metrics(
        val elapsedMs: Long, val cpuMs: Long,
        val pssBeforeKiB: Int, val pssAfterKiB: Int, val outputBytes: Long,
    )
    data class Output(val path: Path, val detail: Int, val metrics: Metrics)
    private data class Terminal(val code: Int, val detail: Int, val metrics: Metrics?)

    private class Connection(
        private val app: Context,
        private val id: Int,
        private val onStarted: () -> Unit,
    ) : AutoCloseable {
        val connected = CompletableDeferred<IBinder>()
        val dead = CompletableDeferred<Unit>()
        val terminal = CompletableDeferred<Terminal>()
        val invalid = CompletableDeferred<Unit>()
        private val workerUid = AtomicInteger(-1)
        private val recipient = IBinder.DeathRecipient { dead.complete(Unit) }
        @Volatile private var remote: IBinder? = null
        private var bound = false
        private val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
            receive(message)
            true
        })
        private val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (remote != null) {
                    // An automatic reconnection is not the original worker.
                    invalid.complete(Unit)
                    return
                }
                remote = binder
                try {
                    binder.linkToDeath(recipient, 0)
                    connected.complete(binder)
                } catch (e: Exception) {
                    dead.complete(Unit)
                    connected.completeExceptionally(IOException("Worker unavailable", e))
                }
            }
            override fun onServiceDisconnected(name: ComponentName) {
                // Service disconnection alone is not a verified Binder death.
                if (!connected.isCompleted) connected.completeExceptionally(IOException("Worker disconnected"))
            }
            override fun onBindingDied(name: ComponentName) {
                if (!connected.isCompleted) connected.completeExceptionally(IOException("Worker binding died"))
            }
            override fun onNullBinding(name: ComponentName) {
                connected.completeExceptionally(IOException("Worker returned no Binder"))
            }
        }

        private fun receive(message: Message) {
            try {
                require(message.arg1 == id && message.sendingUid >= 0 &&
                    message.sendingUid != Process.myUid())
                val uid = message.sendingUid
                if (message.what == ZipWorkerProtocol.STARTED) {
                    require(message.arg2 == uid && workerUid.compareAndSet(-1, uid))
                    onStarted()
                    return
                }
                require(workerUid.get() == -1 || workerUid.get() == uid)
                require(message.what in ZipWorkerProtocol.COMPLETE..ZipWorkerProtocol.BUSY)
                val metrics = if (message.what == ZipWorkerProtocol.COMPLETE) {
                    require(workerUid.get() == uid)
                    val data = message.data
                    Metrics(data.getLong("elapsedMs", -1), data.getLong("cpuMs", -1),
                        data.getInt("pssBeforeKiB", -1), data.getInt("pssAfterKiB", -1),
                        data.getLong("outputBytes", -1)).also {
                        require(it.elapsedMs >= 0 && it.cpuMs >= 0 && it.pssBeforeKiB > 0 &&
                            it.pssAfterKiB > 0 && it.outputBytes > 0)
                    }
                } else null
                terminal.complete(Terminal(message.what, message.arg2, metrics))
            } catch (_: Exception) {
                invalid.complete(Unit)
            }
        }
        fun bind() {
            bound = app.bindService(Intent(app, IsolatedZipWorkerService::class.java),
                serviceConnection, Context.BIND_AUTO_CREATE)
            if (!bound) throw IOException("Worker binding refused")
        }
        fun send(binder: IBinder, operation: Int, input: ParcelFileDescriptor,
                 output: ParcelFileDescriptor, deadline: Long, index: Int,
                 name: String, encoding: ManualZipSubtitleSession.Encoding, runtime: Long) {
            Messenger(binder).send(Message.obtain(null, operation, id, 0).apply {
                replyTo = reply
                data = Bundle().apply {
                    putParcelable("input", input)
                    putParcelable("output", output)
                    putLong("deadlineMs", deadline)
                    putInt("index", index)
                    putString("name", name)
                    putString("encoding", encoding.name)
                    putLong("runtimeMs", runtime)
                }
            })
        }
        suspend fun awaitResult(): Terminal = select {
            terminal.onAwait { it }
            dead.onAwait { throw IOException("Isolated worker died") }
            invalid.onAwait { throw IOException("Invalid worker response") }
        }

        suspend fun abortConfirmed(): Boolean {
            if (terminal.isCompleted || dead.isCompleted) return true
            remote?.let { binder ->
                runCatching {
                    Messenger(binder).send(Message.obtain(null, ZipWorkerProtocol.CANCEL, id, 0).apply {
                        replyTo = reply
                    })
                }
            }
            return withTimeoutOrNull(5_000L) {
                select {
                    terminal.onAwait { true }
                    dead.onAwait { true }
                }
            } == true
        }
        override fun close() {
            remote?.let { runCatching { it.unlinkToDeath(recipient, 0) } }
            if (bound) app.unbindService(serviceConnection)
        }
    }

    suspend fun execute(
        operation: Int,
        input: ParcelFileDescriptor,
        root: Path,
        deadlineMs: Long = 10_000L,
        index: Int = -1,
        name: String = "",
        encoding: ManualZipSubtitleSession.Encoding = ManualZipSubtitleSession.Encoding.AUTO,
        runtimeMs: Long = 0,
        // Status-only callback on Main; must return immediately.
        onStarted: () -> Unit = {},
    ): Output {
        var locked = false
        var created: Path? = null
        val safe = AtomicBoolean(true)
        var delivered = false
        try {
            require(operation in ZipWorkerProtocol.COPY..ZipWorkerProtocol.EXTRACT)
            require(deadlineMs in 1_000L..ZipWorkerProtocol.MAX_DEADLINE_MS && runtimeMs >= 0)
            if (operation == ZipWorkerProtocol.EXTRACT) {
                require(index in 0..511 && name.toByteArray(Charsets.UTF_8).size in 1..512)
            }
            if (quarantined.get() || !gate.tryLock()) throw IOException("Worker unavailable or busy")
            locked = true
            if (quarantined.get()) throw IOException("Worker quarantined")
            val result = withContext(Dispatchers.IO) {
                currentCoroutineContext().ensureActive()
                PrivateArchiveStage.privateDirectory(root)
                val output = Files.createTempFile(root, "worker-", ".private",
                    PosixFilePermissions.asFileAttribute(PrivateArchiveStage.FILE))
                created = output
                Connection(app, 1, onStarted).use { connection ->
                    try {
                        connection.bind()
                        val binder = withTimeout(5_000L) { connection.connected.await() }
                        currentCoroutineContext().ensureActive()
                        ParcelFileDescriptor.open(output.toFile(), ParcelFileDescriptor.MODE_WRITE_ONLY).use { fd ->
                            // Once the send is attempted, remote ownership may exist.
                            safe.set(false)
                            connection.send(binder, operation, input, fd, deadlineMs, index, name, encoding, runtimeMs)
                        }
                        val terminal = withTimeout(deadlineMs + 2_000L) { connection.awaitResult() }
                        safe.set(true)
                        if (terminal.code != ZipWorkerProtocol.COMPLETE) {
                            android.util.Log.i("ErkZipReject", "host op=$operation terminal=${terminal.code} detail=${terminal.detail}")
                            throw IOException("Worker rejected request: operation=$operation terminal=${terminal.code} diagnostic=${terminal.detail}")
                        }
                        val metrics = requireNotNull(terminal.metrics)
                        val limit = when (operation) {
                            ZipWorkerProtocol.COPY -> PrivateArchiveStage.LIMIT
                            ZipWorkerProtocol.INVENTORY -> ZipWorkerProtocol.MAX_INVENTORY
                            else -> VerifiedSrtSidecar.MAX_NORMALIZED_BYTES
                        }
                        require(Files.isRegularFile(output, LinkOption.NOFOLLOW_LINKS) &&
                            Files.getPosixFilePermissions(output, LinkOption.NOFOLLOW_LINKS) == PrivateArchiveStage.FILE)
                        require(Files.size(output) == metrics.outputBytes && metrics.outputBytes in 1..limit.toLong())
                        currentCoroutineContext().ensureActive()
                        Output(output, terminal.detail, metrics)
                    } finally {
                        if (!safe.get()) {
                            withContext(NonCancellable) {
                                if (connection.abortConfirmed()) safe.set(true)
                                else quarantined.set(true)
                            }
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            delivered = true
            return result
        } finally {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    try { input.close() } finally {
                        if (!delivered && safe.get()) created?.let { Files.deleteIfExists(it) }
                    }
                }
            } finally {
                if (locked) gate.unlock()
            }
        }
    }

    fun isQuarantined(): Boolean = quarantined.get()

    private companion object {
        val gate = Mutex()
        val quarantined = AtomicBoolean(false)
    }
}
