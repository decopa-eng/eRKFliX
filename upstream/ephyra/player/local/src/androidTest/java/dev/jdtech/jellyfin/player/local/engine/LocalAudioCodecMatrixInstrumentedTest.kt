package dev.jdtech.jellyfin.player.local.engine

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only PCM observation before output, not physical audio or encoded passthrough proof. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalAudioCodecMatrixInstrumentedTest {
    private data class Fixture(val name: String, val mime: String, val extension: String)
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun main(action: () -> Unit) = inst.runOnMainSync { action() }

    private class PcmProbe : TeeAudioProcessor.AudioBufferSink {
        private var rate = 0
        private var channels = 0
        private var encoding = 0
        private var frames = 0L
        private var active = LongArray(0)

        @Synchronized override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            if (rate != sampleRateHz || channels != channelCount || this.encoding != encoding) {
                rate = sampleRateHz
                channels = channelCount
                this.encoding = encoding
                frames = 0
                active = LongArray(channelCount.coerceIn(0, 8))
            }
        }

        @Synchronized override fun handleBuffer(buffer: ByteBuffer) {
            if (encoding != C.ENCODING_PCM_16BIT || channels !in 1..8) return
            val samples = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            while (samples.remaining() >= channels) {
                for (i in 0 until channels) {
                    if (kotlin.math.abs(samples.get().toInt()) > 100) active[i]++
                }
                frames++
            }
        }

        data class Snapshot(val rate: Int, val channels: Int, val encoding: Int, val frames: Long, val minimumActive: Long)
        @Synchronized fun snapshot() = Snapshot(rate, channels, encoding, frames, active.minOrNull() ?: 0)
        @Synchronized fun resetObservation() { frames = 0; active.fill(0) }
    }

    @Test fun actualStereoAndMultichannelAudioMatrix() = runMatrix(listOf(
            Fixture("ac3", "audio/ac3", "mka"),
            Fixture("eac3", "audio/eac3", "mka"),
            Fixture("flac", "audio/flac", "flac"),
            Fixture("pcm", "audio/raw", "wav"),
            Fixture("aac", "audio/mp4a-latm", "m4a"),
            Fixture("opus", "audio/opus", "ogg"),
        ))

    @Test fun actualTrueHdAndDtsCorePcmMatrix() = runMatrix(listOf(
        Fixture("truehd", "audio/true-hd", "mka"),
        Fixture("dts", "audio/vnd.dts", "mka"),
    ))

    @Test fun actualTrueHdStereoClockDiagnostic() = runMatrix(listOf(
        Fixture("truehd", "audio/true-hd", "mka"),
    ), listOf(2), diagnostic = true)

    // Identical encoded samples remuxed without recoding; changes only the extraction path.
    @Test fun actualTrueHdStereoMp4ClockDiagnostic() = runMatrix(listOf(
        Fixture("truehd", "audio/true-hd", "mp4"),
    ), listOf(2), diagnostic = true)

    @Test fun actualTrueHdDecoderBufferBoundary() = runMatrix(listOf(
        Fixture("truehd", "audio/true-hd", "mka"),
    ), diagnostic = true, boundaryProbe = true)

    @Test fun actualTrueHdCandidateInitialAndPostSeek() = runMatrix(listOf(
        Fixture("truehd", "audio/true-hd", "mka"),
    ), diagnostic = true, boundaryProbe = true, seekProbe = true)

    private fun runMatrix(fixtures: List<Fixture>, channelCounts: List<Int> = listOf(2, 6), diagnostic: Boolean = false, boundaryProbe: Boolean = false, seekProbe: Boolean = false) {
        val failures = mutableListOf<String>()
        for (fixture in fixtures) for (channels in channelCounts) {
            val id = "${fixture.name}-$channels"
            val file = File.createTempFile("audio-matrix-", ".${fixture.extension}", inst.targetContext.cacheDir)
            var player: ExoPlayer? = null
            val sinkCalls = AtomicLong()
            val sinkNonemptyCalls = AtomicLong()
            val sinkConsumedBytes = AtomicLong()
            var counters = "queued=-1 rendered=-1 skipped_input=-1 skipped_output=-1"
            try {
                inst.context.assets.open("audio-matrix/$id.${fixture.extension}").use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
                val probe = PcmProbe()
                var decoder: String? = null
                var advanced = false
                val factory = object : DefaultRenderersFactory(inst.targetContext) {
                    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                        enableAudioOutputPlaybackParams: Boolean): AudioSink {
                        val sink = DefaultAudioSink.Builder(context)
                            .setAudioProcessors(arrayOf(TeeAudioProcessor(probe)))
                            .setEnableFloatOutput(false).build()
                        if (!boundaryProbe) return sink
                        return object : ForwardingAudioSink(sink) {
                            override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
                                val before = buffer.remaining()
                                sinkCalls.incrementAndGet()
                                if (before > 0) sinkNonemptyCalls.incrementAndGet()
                                try {
                                    return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                                } finally {
                                    sinkConsumedBytes.addAndGet((before-buffer.remaining()).coerceAtLeast(0).toLong())
                                }
                            }
                        }
                    }
                }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                main {
                    player = ExoPlayer.Builder(inst.targetContext, factory).build().apply {
                        setAudioAttributes(AudioAttributes.DEFAULT, false)
                        addAnalyticsListener(object : AnalyticsListener {
                            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime,
                                decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                                decoder = decoderName
                            }
                            override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                                advanced = true
                                if (diagnostic) Log.i(TAG, "DIAG audio clock advancing")
                            }
                            override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                                if (diagnostic) Log.w(TAG, "DIAG audio sink error", audioSinkError)
                            }
                            override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                                if (diagnostic) Log.w(TAG, "DIAG audio codec error", audioCodecError)
                            }
                            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                                if (diagnostic) Log.i(TAG, "DIAG playback state=$state")
                            }
                        })
                        setMediaItem(MediaItem.Builder().setMediaId(id).setUri(Uri.fromFile(file)).build())
                        playWhenReady = true
                        prepare()
                    }
                }
                val engine = requireNotNull(player)
                val deadline = SystemClock.elapsedRealtime() + 30_000
                var progress = 0L
                var selected: Format? = null
                var nextDiagnostic = 0L
                while (SystemClock.elapsedRealtime() < deadline) {
                    var passed = false
                    main {
                        check(engine.playerError == null) { "playback error " + engine.playerError?.errorCode }
                        val formats = engine.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                            .flatMap { group -> (0 until group.length).filter {
                                group.isTrackSelected(it) && group.isTrackSupported(it)
                            }.map { group.getTrackFormat(it) } }
                        selected = formats.singleOrNull()
                        progress = engine.currentPosition
                        if (boundaryProbe) engine.audioDecoderCounters?.let {
                            it.ensureUpdated()
                            counters = "queued=${it.queuedInputBufferCount} rendered=${it.renderedOutputBufferCount} skipped_input=${it.skippedInputBufferCount} skipped_output=${it.skippedOutputBufferCount}"
                        }
                        val now = SystemClock.elapsedRealtime()
                        if (diagnostic && now >= nextDiagnostic) {
                            Log.i(TAG, "DIAG state=${engine.playbackState} playing=${engine.isPlaying} advanced=$advanced position=$progress decoder=$decoder selected=${selected?.sampleMimeType} pcm=${probe.snapshot()}")
                            nextDiagnostic = now + 1000
                        }
                        passed = engine.playbackState == Player.STATE_READY && engine.isPlaying &&
                            engine.currentMediaItem?.mediaId == id && advanced && progress >= 2000 &&
                            (fixture.name == "pcm" || decoder != null) && probe.snapshot().frames >= 48000
                    }
                    if (passed) break
                    Thread.sleep(100)
                }
                main {
                    check(engine.playerError == null && engine.isPlaying && advanced && progress >= 2000) {
                        "clock state=${engine.playbackState} playing=${engine.isPlaying} advanced=$advanced progress=$progress decoder=$decoder tracks=${engine.currentTracks.groups.map { it.type to it.isSelected }} pcm=${probe.snapshot()}"
                    }
                }
                val format = requireNotNull(selected)
                check(format.sampleMimeType == fixture.mime && format.channelCount == channels && format.sampleRate == 48000) {
                    "source mime=${format.sampleMimeType} channels=${format.channelCount} rate=${format.sampleRate}"
                }
                val pcm = probe.snapshot()
                check(pcm.rate == 48000 && pcm.encoding == C.ENCODING_PCM_16BIT &&
                    pcm.frames >= 48000 && pcm.minimumActive >= 1000) { "PCM probe $pcm" }
                check(pcm.channels == channels || (channels == 6 && pcm.channels == 2)) { "PCM channels $pcm" }
                val name = decoder ?: "raw-no-decoder-callback"
                check(name.matches(Regex("[A-Za-z0-9._-]{1,128}")))
                check(fixture.name == "pcm" || decoder != null)
                Log.i(TAG, "PASS fixture=$id mime=${format.sampleMimeType} source_channels=$channels pcm_channels=${pcm.channels} rate=${pcm.rate} frames=${pcm.frames} min_active=${pcm.minimumActive} progress_ms=$progress decoder=$name")
                if (seekProbe) {
                    check(name.startsWith("ffmpegLavc60.3.100-truehd"))
                    check(pcm.channels == channels)
                    main {
                        engine.pause()
                        advanced = false
                        engine.seekTo(7_000)
                    }
                    val readyDeadline = SystemClock.elapsedRealtime() + 15_000
                    var ready = false
                    while (SystemClock.elapsedRealtime() < readyDeadline) {
                        main {
                            check(engine.playerError == null)
                            ready = !engine.playWhenReady && engine.playbackState == Player.STATE_READY &&
                                kotlin.math.abs(engine.currentPosition - 7_000) <= 250
                        }
                        if (ready) break
                        Thread.sleep(50)
                    }
                    check(ready) { "seek did not settle: $id" }
                    main {
                        probe.resetObservation()
                        advanced = false
                        engine.play()
                    }
                    val resumeDeadline = SystemClock.elapsedRealtime() + 20_000
                    var resumed = false
                    while (SystemClock.elapsedRealtime() < resumeDeadline) {
                        main {
                            check(engine.playerError == null)
                            progress = engine.currentPosition
                            resumed = engine.isPlaying && engine.playbackState == Player.STATE_READY &&
                                engine.currentMediaItem?.mediaId == id && advanced &&
                                progress >= 9_000 && probe.snapshot().frames >= 48_000
                        }
                        if (resumed) break
                        Thread.sleep(50)
                    }
                    check(resumed) { "no fresh PCM and clock after seek: $id ${probe.snapshot()}" }
                    val post = probe.snapshot()
                    check(post.rate == 48000 && post.channels == channels &&
                        post.encoding == C.ENCODING_PCM_16BIT &&
                        post.frames >= 48_000 && post.minimumActive >= 1_000)
                    Log.i(TAG, "PASS seek fixture=$id pcm_channels=${post.channels} rate=${post.rate} frames=${post.frames} min_active=${post.minimumActive} progress_ms=$progress")
                }
            } catch (e: Exception) {
                failures.add(id)
                Log.e(TAG, "FAIL fixture=$id type=${e.javaClass.simpleName} message=${e.message?.take(400)}", e)
            } finally {
                if (boundaryProbe) {
                    Log.i(TAG, "BOUNDARY fixture=$id $counters sink_calls=${sinkCalls.get()} sink_nonempty_calls=${sinkNonemptyCalls.get()} sink_consumed_bytes=${sinkConsumedBytes.get()}")
                }
                main { player?.release() }
                file.delete()
            }
        }
        check(failures.isEmpty()) { "Audio matrix failures: $failures" }
    }

    private companion object { const val TAG = "eRKVISION.AudioMatrix" }
}
