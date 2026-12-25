package dev.jdtech.jellyfin.core.presentation.household

import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real decoder, real track groups and production selection helper; not a display mode test. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalUhdVideoSelectionInstrumentedTest {
    @Test fun actualUhdVideoRepresentationsSwitchAndReturn(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val file = File(context.cacheDir, "selection-" + UUID.randomUUID() + ".mp4")
        val drain = HandlerThread("selection-image-drain").apply { start() }
        var reader: ImageReader? = null
        var player: ExoPlayer? = null
        val images = AtomicInteger()
        // Main application looper only.
        var decoderSize: Pair<Int, Int>? = null
        var formatEvents = 0
        try {
            inst.context.assets.open("local-uhd-two-video.mp4").use { src ->
                file.outputStream().use { dst -> src.copyTo(dst) }
            }
            // Bounded sink receives decoded images; it is not a physical display or pixel-quality measurement.
            val sink = ImageReader.newInstance(1280, 720, ImageFormat.PRIVATE, 4)
            reader = sink
            sink.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.use { images.incrementAndGet() }
            }, Handler(drain.looper))
            inst.runOnMainSync {
                player = ExoPlayer.Builder(context).build().apply {
                    addAnalyticsListener(object : AnalyticsListener {
                        override fun onVideoInputFormatChanged(
                            eventTime: AnalyticsListener.EventTime,
                            format: Format,
                            decoderReuseEvaluation: DecoderReuseEvaluation?,
                        ) {
                            decoderSize = format.width to format.height
                            formatEvents++
                        }
                    })
                    setVideoSurface(sink.surface)
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    playWhenReady = false
                    prepare()
                }
            }
            val engine = requireNotNull(player)
            withTimeout(25_000L) {
                while (true) {
                    var ready = false
                    inst.runOnMainSync {
                        check(engine.playerError == null) { "UHD fixture prepare failed: ${engine.playerError?.errorCodeName}" }
                        ready = engine.playbackState == Player.STATE_READY &&
                            localVideoChoices(engine.currentTracks).size == 2
                    }
                    if (ready) break
                    delay(100)
                }
            }
            inst.runOnMainSync {
                assertEquals(setOf(2560 to 1440,3840 to 2160),
                    localVideoChoices(engine.currentTracks).map {
                        val f = it.group.getTrackFormat(it.index)
                        f.width to f.height
                    }.toSet())
            }
            for ((width, height) in listOf(2560 to 1440,3840 to 2160,2560 to 1440)) {
                var beforeEvents = 0
                var sameDecoder = false
                inst.runOnMainSync {
                    beforeEvents = formatEvents
                    sameDecoder = decoderSize == (width to height)
                    val choice = localVideoChoices(engine.currentTracks).single {
                        val f = it.group.getTrackFormat(it.index)
                        f.width == width && f.height == height
                    }
                    check(engine.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS))
                    engine.trackSelectionParameters = requireNotNull(
                        localVideoSelection(engine.trackSelectionParameters, engine.currentTracks, choice))
                    engine.play()
                }
                var firstImages: Int? = null
                var firstPosition: Long? = null
                var observedImages = 0
                var progress = 0L
                withTimeout(20_000L) {
                    while (true) {
                        var matched = false
                        var position = 0L
                        inst.runOnMainSync {
                            check(engine.playerError == null) { "UHD fixture switch failed: ${engine.playerError?.errorCodeName}" }
                            check(engine.playbackState != Player.STATE_ENDED) { "Fixture ended too early" }
                            val selected = localVideoChoices(engine.currentTracks).filter { it.group.isTrackSelected(it.index) }
                            val f = selected.singleOrNull()?.let { it.group.getTrackFormat(it.index) }
                            matched = f?.width == width && f.height == height &&
                                decoderSize == (width to height) &&
                                (sameDecoder || formatEvents > beforeEvents) &&
                                engine.videoSize.width == width && engine.videoSize.height == height &&
                                engine.isPlaying
                            position = engine.currentPosition
                        }
                        if (matched) {
                            val startImages = firstImages ?: images.get().also { firstImages = it }
                            val startPosition = firstPosition ?: position.also { firstPosition = it }
                            observedImages = images.get() - startImages
                            progress = position - startPosition
                            if (observedImages >= 5 && progress >= 1000) break
                        } else {
                            firstImages = null
                            firstPosition = null
                        }
                        delay(100)
                    }
                }
                android.util.Log.i("eRKVISION.UhdSelectionFixture",
                    "PASS decoded ${width}x${height} images=$observedImages progress_ms=$progress")
            }
            inst.runOnMainSync {
                engine.trackSelectionParameters = requireNotNull(
                    localVideoSelection(engine.trackSelectionParameters, engine.currentTracks, null))
                assertTrue(engine.trackSelectionParameters.overrides.values.none {
                    it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO
                })
                engine.release()
                player = null
            }
            android.util.Log.i("eRKVISION.UhdSelectionFixture", "PASS auto cleared video override")
        } finally {
            inst.runOnMainSync { player?.release() }
            reader?.setOnImageAvailableListener(null, null)
            drain.quitSafely()
            drain.join(5000)
            reader?.close()
            file.delete()
        }
    }
}
