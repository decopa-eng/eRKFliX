package dev.jdtech.jellyfin.player.local.engine

import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import timber.log.Timber

/** Actual renderer callbacks on a synthetic local AVC asset, not physical display output. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalVideoTelemetryInstrumentedTest {
    @Test fun actualRendererAndReleaseEmitBoundedTelemetry(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "ci-video-" + UUID.randomUUID() + ".mp4")
        val rows = CopyOnWriteArrayList<String>()
        val videoEvidence = CopyOnWriteArrayList<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (tag == "eRKVISION.Video") rows.add(message)
                if (tag == "eRKVISION.VideoEvidence") videoEvidence.add(message)
            }
        }
        val drain = HandlerThread("ci-video-drain").apply { start() }
        var reader: ImageReader? = null
        var player: ExoPlayer? = null
        val images = AtomicInteger()
        Timber.plant(tree)
        try {
            instrumentation.context.assets.open("telemetry-avc.mp4").use { src ->
                file.outputStream().use { dst -> src.copyTo(dst) }
            }
            val sink = ImageReader.newInstance(640, 360, ImageFormat.PRIVATE, 4)
            reader = sink
            sink.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.use { images.incrementAndGet() }
            }, Handler(drain.looper))
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(context).build().apply {
                    addAnalyticsListener(LocalVideoTelemetry())
                    setVideoSurface(sink.surface)
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    playWhenReady = true
                    prepare()
                }
            }
            val engine = requireNotNull(player)
            withTimeout(60_000L) {
                while (true) {
                    var ended = false
                    instrumentation.runOnMainSync {
                        check(engine.playerError == null) { "Synthetic AVC playback failed" }
                        ended = engine.playbackState == Player.STATE_ENDED
                    }
                    if (ended) break
                    delay(100)
                }
            }
            instrumentation.runOnMainSync { engine.release(); player = null }
            withTimeout(10_000L) {
                while (rows.none { it.startsWith("renderer_end ") } ||
                    rows.none { it.startsWith("session_end ") }) delay(50)
            }
            val renderer = rows.filter { it.startsWith("renderer_end ") }
            val sessions = rows.filter { it.startsWith("session_end ") }
            assertEquals(1, renderer.size)
            assertEquals(1, sessions.size)
            val r = renderer.single().split(" ").drop(1).associate {
                it.substringBefore("=") to it.substringAfter("=")
            }
            val s = sessions.single().split(" ").drop(1).associate {
                it.substringBefore("=") to it.substringAfter("=")
            }
            assertEquals(setOf("decoder", "decoder_initializations", "rendered_buffers", "dropped_buffers",
                "skipped_output_buffers", "max_consecutive_dropped"), r.keys)
            assertEquals(setOf("first_observed_buffer_to_frame_ms", "post_frame_buffer_events",
                "post_frame_buffer_ms"), s.keys)
            assertTrue(r.getValue("decoder") != "unknown" && safeDecoderName(r.getValue("decoder")) != null)
            assertTrue(r.getValue("decoder_initializations").toLong() >= 1)
            val rendered = r.getValue("rendered_buffers").toInt()
            val dropped = r.getValue("dropped_buffers").toInt()
            val skipped = r.getValue("skipped_output_buffers").toInt()
            val max = r.getValue("max_consecutive_dropped").toInt()
            assertTrue(rendered > 0 && LocalRendererCounts.from(rendered,dropped,skipped,max) != null)
            assertTrue("ImageReader received real output", images.get() > 0)
            assertTrue(videoEvidence.any { it == "decoder_input size=640x360" })
            assertTrue(videoEvidence.any { it == "reported_video_size size=640x360" })
            assertTrue(videoEvidence.any { it == "first_frame_observed" })
            assertTrue(videoEvidence.any { it.startsWith("decoder_initialized name=") &&
                it.substringAfter("name=") != "unknown" && safeDecoderName(it.substringAfter("name=")) != null })
            android.util.Log.i("eRKVISION.VideoFixture", "PASS independent decoder input and reported size 640x360 plus first frame")
            assertTrue(s.getValue("first_observed_buffer_to_frame_ms").let { it == "unknown" || it.toLong() >= 0 })
            assertTrue(s.getValue("post_frame_buffer_events").toLong() >= 0)
            assertTrue(s.getValue("post_frame_buffer_ms").toLong() >= 0)
            // Emit only the already bounded synthetic summaries for CI evidence.
            android.util.Log.i("eRKVISION.VideoFixture", renderer.single())
            android.util.Log.i("eRKVISION.VideoFixture", sessions.single())
            android.util.Log.i("eRKVISION.VideoFixture", "PASS actual AVC end and telemetry images=" + images.get())
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            reader?.setOnImageAvailableListener(null, null)
            drain.quitSafely()
            drain.join(5000)
            reader?.close()
            Timber.uproot(tree)
            file.delete()
        }
    }
}
