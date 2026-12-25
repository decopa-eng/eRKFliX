package dev.jdtech.jellyfin.player.local.archive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZipClientDeathInstrumentedTest {
    @Test fun clientProcessDeathStopsBlockedWorkerAndAllowsStageRecovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "erkvision-manual-zip-v1")
        assertFalse(root.exists())
        val thread = HandlerThread("zip-ci-death-observer").apply { start() }
        data class Event(val what: Int, val hostPid: Int, val workerUid: Int, val binder: IBinder?,
                         val writer: ParcelFileDescriptor?)
        val events = LinkedBlockingQueue<Event>()
        val reply = Messenger(Handler(thread.looper) { m ->
            @Suppress("DEPRECATION")
            val writer = m.data.getParcelable<ParcelFileDescriptor>("writer")
            events.add(Event(m.what,m.arg1,m.arg2,m.data.getBinder("worker"),writer))
            true
        })
        val connected = CountDownLatch(1)
        val hostDied = CountDownLatch(1)
        val workerDied = CountDownLatch(1)
        val hostRef = java.util.concurrent.atomic.AtomicReference<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (hostRef.compareAndSet(null,binder)) {
                    binder.linkToDeath({hostDied.countDown()},0)
                    connected.countDown()
                }
            }
            override fun onServiceDisconnected(name: ComponentName) {}
        }
        val observerWorker = java.util.concurrent.atomic.AtomicReference<IBinder>()
        val observerReady = CountDownLatch(1)
        val workerConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (observerWorker.compareAndSet(null,binder)) observerReady.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) {}
        }
        var bound = false
        var workerBound = false
        var writer: ParcelFileDescriptor? = null
        try {
            bound = context.bindService(Intent(context, ZipDeathFixtureClientService::class.java),
                connection, Context.BIND_AUTO_CREATE)
            assertTrue(bound)
            assertTrue(connected.await(15,TimeUnit.SECONDS))
            val host = Messenger(requireNotNull(hostRef.get()))
            host.send(Message.obtain(null,100).apply { replyTo = reply })
            val event = requireNotNull(events.poll(15,TimeUnit.SECONDS))
            val started = SystemClock.elapsedRealtime()
            assertEquals(102,event.what)
            writer = requireNotNull(event.writer)
            assertNotEquals(Process.myPid(),event.hostPid)
            assertNotEquals(Process.myUid(),event.workerUid)
            val worker = requireNotNull(event.binder)
            worker.linkToDeath({workerDied.countDown()},0)
            // Keep the service bound independently of the dying request
            // owner; ordinary last-client unbind cannot explain death.
            workerBound = context.bindService(Intent(context, IsolatedZipWorkerService::class.java),
                workerConnection, Context.BIND_AUTO_CREATE)
            assertTrue(workerBound)
            assertTrue(observerReady.await(5,TimeUnit.SECONDS))
            assertEquals(worker,observerWorker.get())
            val names = requireNotNull(root.list()).toSet()
            assertEquals(2,names.size)
            assertTrue("owner.lock" in names)
            val stage = File(root,names.single { it!="owner.lock" })
            val out = requireNotNull(stage.listFiles()).single()
            assertTrue(out.name.matches(Regex("worker-[0-9]{1,20}\\.private")))
            assertEquals(0L,out.length())
            try {
                ArchiveStageOwner.Owner.openWorker(root.toPath()).use { fail("Live client lock bypassed") }
            } catch (_: java.io.IOException) {}
            // Kill the request owner before the 15s worker deadline. Do not
            // kill the worker from instrumentation or send CANCEL.
            assertNull(events.poll(250,TimeUnit.MILLISECONDS))
            val start=SystemClock.elapsedRealtime()
            host.send(Message.obtain(null,101).apply { replyTo=reply })
            assertTrue("No actual host Binder death",hostDied.await(5,TimeUnit.SECONDS))
            assertTrue("No actual worker Binder death",workerDied.await(5,TimeUnit.SECONDS))
            assertTrue("Worker did not die promptly",SystemClock.elapsedRealtime()-start<5_000)
            assertTrue("Cannot distinguish watchdog from owner death",SystemClock.elapsedRealtime()-started<10_000)
            assertFalse(worker.isBinderAlive)
            assertTrue(requireNotNull(writer).fileDescriptor.valid())
            assertTrue(out.exists())
            assertEquals(0L,out.length())
            assertNull(events.poll(100,TimeUnit.MILLISECONDS))
            // Only now obtain ownership and sweep the previous client's real
            // stage. This is an ordered recovery test, not a claim about an
            // automatic restart that races ahead of worker death.
            ArchiveStageOwner.Owner.openWorker(root.toPath()).use {
                assertEquals(setOf("owner.lock"),root.list()?.toSet())
                assertFalse(stage.exists())
            }
        } finally {
            if(workerBound) context.unbindService(workerConnection)
            if(bound) context.unbindService(connection)
            writer?.close()
            thread.quitSafely()
        }
    }
}
