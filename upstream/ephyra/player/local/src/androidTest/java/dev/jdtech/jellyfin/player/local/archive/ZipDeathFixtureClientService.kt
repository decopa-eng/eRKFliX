package dev.jdtech.jellyfin.player.local.archive

import android.app.Service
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
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/**
 * Test-only secondary same-UID client. It owns the real archive-stage lock
 * and a pipe whose writer remains open. The instrumentation observer lives
 * in the main test process and is not the worker's reply endpoint.
 */
class ZipDeathFixtureClientService : Service() {
    private var observer: Messenger? = null
    private var worker: IBinder? = null
    private var owner: ArchiveStageOwner.Owner? = null
    private var pipe: Array<ParcelFileDescriptor>? = null
    private var bound = false
    private var observerUid = -1
    private val host = Messenger(Handler(Looper.getMainLooper()) { message ->
        when (message.what) {
            100 -> {
                require(observer == null && message.sendingUid == Process.myUid())
                observer = requireNotNull(message.replyTo)
                observerUid = message.sendingUid
                start()
            }
            101 -> {
                require(message.sendingUid == observerUid && message.replyTo?.binder == observer?.binder)
                // No unbind, close, cancel command or cleanup: emulate loss
                // of the actual request owner while its worker is live.
                Process.killProcess(Process.myPid())
            }
        }
        true
    })
    private val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == ZipWorkerProtocol.STARTED) {
            require(message.arg1 == 1 && message.sendingUid == message.arg2)
            require(message.sendingUid != Process.myUid())
            val event = Message.obtain(null, 102, Process.myPid(), message.arg2)
            // Observer retains an independent writer descriptor across our
            // death: otherwise the worker could see ordinary EOF instead.
            ParcelFileDescriptor.dup(requireNotNull(pipe)[1].fileDescriptor).use { writer ->
                event.data = Bundle().apply {
                    putBinder("worker", requireNotNull(worker))
                    putParcelable("writer", writer)
                }
                requireNotNull(observer).send(event)
            }
        } else {
            requireNotNull(observer).send(Message.obtain(null, 103, message.what, message.arg1))
        }
        true
    })
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            worker = binder
            val stage = requireNotNull(owner).createWorkerStage()
            val out = Files.createTempFile(stage, "worker-", ".private",
                PosixFilePermissions.asFileAttribute(PrivateArchiveStage.FILE))
            val fds = ParcelFileDescriptor.createPipe()
            pipe = fds
            ParcelFileDescriptor.open(out.toFile(), ParcelFileDescriptor.MODE_WRITE_ONLY).use { destination ->
                Messenger(binder).send(Message.obtain(null, ZipWorkerProtocol.COPY, 1, 0).apply {
                    replyTo = reply
                    data = Bundle().apply {
                        putParcelable("input", fds[0])
                        putParcelable("output", destination)
                        putLong("deadlineMs", 15_000L)
                    }
                })
            }
        }
        override fun onServiceDisconnected(name: ComponentName) {}
    }
    private fun start() {
        val root = cacheDir.toPath().resolve("erkvision-manual-zip-v1")
        Files.createDirectory(root, PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR))
        owner = ArchiveStageOwner.Owner.openWorker(root)
        bound = bindService(Intent(this, IsolatedZipWorkerService::class.java),
            connection, Context.BIND_AUTO_CREATE)
        check(bound)
    }
    override fun onBind(intent: Intent?): IBinder = host.binder
    override fun onDestroy() {
        if (bound) unbindService(connection)
        pipe?.forEach { runCatching { it.close() } }
        // Do not claim that normal destroy proves worker termination.
        // Leave stage untouched; test only, disposable process.
        owner?.close()
        super.onDestroy()
    }
}
