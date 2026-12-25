package dev.jdtech.jellyfin.player.local.engine

import android.content.Context
import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

/** Observes audio-sink media clock versus scheduled video release, not physical lip sync. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalAvClockInstrumentedTest {
    private data class Clock(val rawUs: Long, val streamOffsetUs: Long, val sampledNs: Long, val speed: Float)
    private data class Pairing(val ptsUs: Long, val clock: Clock, val releaseNs: Long) {
        val ageUs get() = (releaseNs - clock.sampledNs) / 1000
        val skewUs get() = ptsUs - (clock.rawUs - clock.streamOffsetUs + (ageUs * clock.speed.toDouble()).toLong())
    }

    @Test fun actualAudioSinkAndVideoReleaseClockBeforeAndAfterSeek() = runClockMeasurement(false)

    @Test fun actualClockAfterPauseSeekAndSpeedChange() = runClockMeasurement(true)

    private fun runClockMeasurement(speedChange: Boolean) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val file = File.createTempFile("av-clock-", ".mp4", context.cacheDir)
        val drain = HandlerThread("av-clock-images").apply { start() }
        val sink = ImageReader.newInstance(640, 360, ImageFormat.PRIVATE, 4)
        val images = AtomicInteger()
        val clock = AtomicReference<Clock?>()
        val pairs = mutableListOf<Pairing>()
        val lock = Any()
        var player: ExoPlayer? = null
        var audioAdvancing = false
        var audioAdvanceEvents = 0
        try {
            inst.context.assets.open("av-clock.mp4").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            sink.setOnImageAvailableListener({ reader ->
                reader.acquireLatestImage()?.use { images.incrementAndGet() }
            }, Handler(drain.looper))
            val factory = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                    enableAudioOutputPlaybackParams: Boolean): AudioSink =
                    object : ForwardingAudioSink(DefaultAudioSink.Builder(context).build()) {
                        private var streamOffsetUs = C.TIME_UNSET
                        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
                            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
                            streamOffsetUs = outputStreamOffsetUs
                            clock.set(null)
                        }
                        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
                            val before = System.nanoTime()
                            val position = super.getCurrentPositionUs(sourceEnded)
                            val after = System.nanoTime()
                            if (position != AudioSink.CURRENT_POSITION_NOT_SET &&
                                streamOffsetUs != C.TIME_UNSET && after - before <= 2_000_000L) {
                                clock.set(Clock(position, streamOffsetUs, before + (after-before)/2, super.getPlaybackParameters().speed))
                            } else clock.set(null)
                            return position
                        }
                        override fun flush() {
                            clock.set(null)
                            super.flush()
                        }
                    }
            }
            inst.runOnMainSync {
                player = ExoPlayer.Builder(context, factory).build().apply {
                    addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime,
                            playoutStartSystemTimeMs: Long) { audioAdvancing = true; audioAdvanceEvents++ }
                    })
                    setVideoFrameMetadataListener { pts, release, _, _ ->
                        val sample = clock.get()
                        if (sample != null && release != C.TIME_UNSET && pts in 0..20_000_000L) {
                            val pair = Pairing(pts, sample, release)
                            if (pair.ageUs in 0..100_000L) synchronized(lock) {
                                if (pairs.size < 1000) pairs.add(pair)
                            }
                        }
                    }
                    setVideoSurface(sink.surface)
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    playWhenReady = true
                    prepare()
                }
            }
            val engine = requireNotNull(player)
            fun measure(label: String, startUs: Long, endUs: Long, speed: Float = 1f) {
                val baseline = images.get()
                val deadline = SystemClock.elapsedRealtime() + 30_000
                var complete = false
                while (SystemClock.elapsedRealtime() < deadline) {
                    inst.runOnMainSync {
                        check(engine.playerError == null) { "player error ${engine.playerError?.errorCodeName}" }
                        check(engine.playbackState != Player.STATE_ENDED)
                        complete = engine.isPlaying && audioAdvancing &&
                            engine.currentPosition >= endUs/1000 && engine.playbackParameters.speed == speed && images.get()-baseline >= 20
                    }
                    if (complete) break
                    Thread.sleep(50)
                }
                check(complete) { "no actual audio/video playback progress: $label" }
                val samples = synchronized(lock) { pairs.filter { it.ptsUs in startUs..endUs && it.clock.speed == speed }.toList() }
                check(samples.size >= 24) { "insufficient comparable clock samples: $label count=${samples.size}" }
                val skew = samples.map { it.skewUs }.sorted()
                val absolute = skew.map { abs(it) }.sorted()
                val median = skew[skew.size/2]
                val p95 = absolute[(absolute.size*95+99)/100-1]
                val maximum = absolute.last()
                Log.i(TAG, "MEASURE phase=$label samples=${samples.size} median_us=$median p95_abs_us=$p95 max_abs_us=$maximum images=${images.get()-baseline} offset_us=${samples.first().clock.streamOffsetUs} first_audio_raw_us=${samples.first().clock.rawUs} first_video_pts_us=${samples.first().ptsUs}")
                if (speedChange) {
                    samples.forEachIndexed { index, pair ->
                        Log.i(TAG, "PAIR phase=$label index=$index pts_us=${pair.ptsUs} audio_raw_us=${pair.clock.rawUs} offset_us=${pair.clock.streamOffsetUs} sample_ns=${pair.clock.sampledNs} release_ns=${pair.releaseNs} speed=${pair.clock.speed} skew_us=${pair.skewUs}")
                    }
                }
                // Predeclared coarse emulator investigation bounds, not physical lip-sync tolerances.
                check(abs(median) <= 150_000 && p95 <= 250_000 && maximum <= 500_000) {
                    "clock relation outside diagnostic bounds: $label"
                }
                Log.i(TAG, "PASS phase=$label")
            }
            measure("initial", 2_000_000, 6_000_000)
            if (speedChange) {
                var pausedAt = 0L
                inst.runOnMainSync { engine.pause(); pausedAt = engine.currentPosition }
                Thread.sleep(500)
                inst.runOnMainSync {
                    check(!engine.isPlaying && abs(engine.currentPosition-pausedAt) <= 250)
                    clock.set(null)
                    synchronized(lock) { pairs.clear() }
                    audioAdvancing = false
                    engine.seekTo(10_000)
                    engine.playbackParameters = PlaybackParameters(1.5f)
                }
                val deadline = SystemClock.elapsedRealtime() + 15_000
                var ready = false
                while (SystemClock.elapsedRealtime() < deadline) {
                    inst.runOnMainSync {
                        check(engine.playerError == null)
                        ready = engine.playbackState == Player.STATE_READY && !engine.playWhenReady &&
                            abs(engine.currentPosition-10_000) <= 250 && engine.playbackParameters.speed == 1.5f
                    }
                    if (ready) break
                    Thread.sleep(50)
                }
                check(ready) { "paused seek/speed transition not ready" }
                inst.runOnMainSync {
                    Log.i(TAG, "TRANSITION paused_seek_ready position_ms=${engine.currentPosition} speed=${engine.playbackParameters.speed} audio_events=$audioAdvanceEvents")
                    engine.play()
                }
                measure("after_speed_seek", 12_000_000, 16_000_000, 1.5f)
            } else {
                inst.runOnMainSync { engine.seekTo(10_000) }
                measure("after_seek", 12_000_000, 16_000_000)
            }
        } finally {
            inst.runOnMainSync { player?.release() }
            sink.setOnImageAvailableListener(null, null)
            drain.quitSafely()
            drain.join(5000)
            sink.close()
            file.delete()
        }
    }
    private companion object { const val TAG = "eRKVISION.AvClock" }
}
