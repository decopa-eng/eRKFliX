package dev.jdtech.jellyfin.player.local.engine

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.player.local.engine.mpv.MPVPlayer
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

/** Actual MPVPlayer queue and PCM admission. No UI, video surface or physical output timing. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MpvAudioDelayPreviewInstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun main(action: () -> Unit) = inst.runOnMainSync { action() }

    private fun await(stage: String, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 60_000
        while (SystemClock.elapsedRealtime() < end) {
            if (predicate()) return
            Thread.sleep(100)
        }
        error("Timeout: $stage")
    }

    private data class Result(val value: Int?)

    @Test fun actualAdapterSignedReadbackAndOwnership() {
        val context = inst.targetContext
        val first = File.createTempFile("preview-delay-first-", ".mp4", context.cacheDir)
        val second = File.createTempFile("preview-delay-second-", ".mp4", context.cacheDir)
        var player: MPVPlayer? = null
        val results = LinkedBlockingQueue<Result>()
        try {
            context.assets.open("mpv-delay.mp4").use { source ->
                first.outputStream().use { source.copyTo(it) }
            }
            first.copyTo(second, overwrite = true)
            main {
                player = MPVPlayer(context, handleAudioFocus = false, videoOutput = "null",
                    audioOutput = "audiotrack", hwDec = "no", enableAudioDelayPreview = true)
            }
            val engine = requireNotNull(player)
            fun load(file: File, id: String) {
                main {
                    engine.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(file)).setMediaId(id).build())
                    engine.playWhenReady = true
                    engine.prepare()
                }
                await("ready and advancing $id") {
                    var ready = false
                    main {
                        check(engine.playerError == null)
                        ready = engine.playbackState == Player.STATE_READY && engine.isPlaying &&
                            engine.currentMediaItem?.mediaId == id && engine.currentPosition in 1000L..10000L
                    }
                    ready
                }
                main { engine.pause() }
            }
            fun verify(stage: String, expected: Int) {
                var readback: Double? = null
                await(stage) {
                    main { readback = engine.readAudioDelayPreviewMs() }
                    readback?.let { abs(it - expected) < 0.5 } == true
                }
                Log.i(TAG, "PASS stage=$stage expected=$expected readback=$readback")
            }
            fun request(id: String, ms: Int) {
                check(results.isEmpty())
                main {
                    check(engine.requestAudioDelayPreview(id, ms) { results.add(Result(it)) })
                }
                val actual = requireNotNull(results.poll(15, TimeUnit.SECONDS)) { "Missing native result" }
                check(actual.value == ms) { "Native admission/readback returned ${actual.value}" }
            }
            load(first, "first")
            verify("initial_zero", 0)
            request("first", 350)
            verify("positive", 350)
            request("first", -250)
            verify("negative", -250)
            main { engine.seekTo(5000L) }
            await("same file seek") {
                var ready = false
                main {
                    check(engine.playerError == null)
                    ready = engine.playbackState == Player.STATE_READY &&
                        engine.currentMediaItem?.mediaId == "first" &&
                        abs(engine.currentPosition - 5000L) <= 700L
                }
                ready
            }
            verify("same_file_seek", -250)
            main {
                check(!engine.requestAudioDelayPreview("wrong", 200) { error("wrong ID accepted") })
                check(!engine.requestAudioDelayPreview("first", 1001) { error("invalid range accepted") })
            }
            verify("invalid_requests_unchanged", -250)
            request("first", 500)
            verify("before_new_file", 500)
            load(second, "second")
            verify("new_file_zero", 0)
            main { check(!engine.requestAudioDelayPreview("first", 100) { error("old ID accepted") }) }
            request("second", -350)
            verify("second_file_negative", -350)
            main {
                engine.stop()
                check(!engine.requestAudioDelayPreview("second", 100) { error("stopped request accepted") })
            }
            verify("stop_zero", 0)
            main {
                engine.release()
                player = null
                check(engine.readAudioDelayPreviewMs() == null)
                check(!engine.requestAudioDelayPreview("second", 100) { error("released request accepted") })
            }
            Log.i(TAG, "PASS released adapter rejects read and request")
        } finally {
            main { player?.release() }
            first.delete()
            second.delete()
        }
    }

    private companion object { const val TAG = "eRKVISION.MpvDelayPreview" }
}
