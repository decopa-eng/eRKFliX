package dev.jdtech.jellyfin.player.local.engine

import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.player.local.domain.NetworkRecovery
import dev.jdtech.jellyfin.player.local.engine.mpv.MPVPlayer
import java.net.Proxy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Native mpv transport with a disposable loopback server and real player state.
 * The domain retry gate is invoked by the fixture, not by a real PlayerViewModel.
 * Null audio/video outputs: no physical render or receiver claim.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MpvHttpRecoveryInstrumentedTest {
    @Test fun actualNativeConnectionFailureDenialAndManualRecovery(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).build()
        var player: MPVPlayer? = null
        var now = 0L
        val network = NetworkRecovery(
            setOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT),
        ) { now }
        val itemId = "native-loopback-audio"

        fun control(path: String) {
            require(path == "enable-denial" || path == "allow")
            client.newCall(Request.Builder().url("http://127.0.0.1:18765/$path").build())
                .execute().use { check(it.code == 200) }
        }

        suspend fun awaitError(engine: MPVPlayer): Int = withTimeout(90_000L) {
            while (true) {
                var code: Int? = null
                inst.runOnMainSync {
                    if (engine.playbackState == Player.STATE_IDLE) code = engine.playerError?.errorCode
                }
                code?.let { return@withTimeout it }
                delay(100)
            }
            error("unreachable")
        }

        try {
            inst.runOnMainSync {
                player = MPVPlayer.Builder(inst.targetContext)
                    .setAudioAttributes(AudioAttributes.DEFAULT, false)
                    .setAudioOutput("null")
                    .setVideoOutput("null")
                    .setHwDec("no")
                    .build().apply {
                        setMediaItem(MediaItem.Builder().setMediaId(itemId)
                            .setUri("http://127.0.0.1:18766/media.wav").build())
                        playWhenReady = false
                        prepare()
                    }
            }
            val engine = requireNotNull(player)
            val first = awaitError(engine)
            check(first == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                first == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
                "Expected native connection error, got $first"
            }
            assertEquals(NetworkRecovery.OnError.WAIT, network.onError(first, itemId, true))
            android.util.Log.i("eRKVISION.MpvHttpFixture", "PASS actual native connection failure")
            control("enable-denial")
            assertEquals(NetworkRecovery.Check.RETRY, network.check(itemId))
            inst.runOnMainSync { engine.prepare() }
            val denied = awaitError(engine)
            assertEquals(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, denied)
            assertEquals(NetworkRecovery.OnError.GIVE_UP, network.onError(denied, itemId, true))
            repeat(100) {
                now += 100
                assertEquals(NetworkRecovery.Check.STOPPED, network.check(itemId))
            }
            android.util.Log.i("eRKVISION.MpvHttpFixture", "PASS actual native HTTP denial ends domain retry")
            control("allow")
            inst.runOnMainSync {
                check(engine.currentMediaItem?.mediaId == itemId)
                check(!engine.playWhenReady)
                engine.prepare() // Explicit user-equivalent retry, not automatic recovery.
            }
            withTimeout(60_000L) {
                while (true) {
                    var ready = false
                    inst.runOnMainSync {
                        check(engine.playerError == null) { "Manual retry failed: ${engine.playerError?.errorCodeName}" }
                        ready = engine.playbackState == Player.STATE_READY &&
                            engine.currentMediaItem?.mediaId == itemId && !engine.playWhenReady
                    }
                    if (ready) break
                    delay(100)
                }
            }
            inst.runOnMainSync { engine.play() }
            withTimeout(30_000L) {
                while (true) {
                    var advanced = false
                    inst.runOnMainSync {
                        check(engine.playerError == null)
                        advanced = engine.isPlaying && engine.currentPosition >= 1000 &&
                            engine.currentMediaItem?.mediaId == itemId
                    }
                    if (advanced) break
                    delay(100)
                }
            }
            android.util.Log.i("eRKVISION.MpvHttpFixture", "PASS manual native retry preserves item and paused state then advances")
        } finally {
            inst.runOnMainSync { player?.release() }
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
