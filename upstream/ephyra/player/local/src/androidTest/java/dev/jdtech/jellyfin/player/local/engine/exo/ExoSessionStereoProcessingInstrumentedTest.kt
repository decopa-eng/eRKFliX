package dev.jdtech.jellyfin.player.local.engine.exo

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.domain.playback.port.DeviceCodecs
import dev.jdtech.jellyfin.player.local.engine.EnginePlayer
import dev.jdtech.jellyfin.player.local.engine.PlayerEngineConfig
import dev.jdtech.jellyfin.player.local.engine.SessionAudioProcessing
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith

/** Actual normal engine factory with an explicit session config, not user UI or AVR acceptance. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ExoSessionStereoProcessingInstrumentedTest {
    @Test fun actualEnginePreserveAndExplicitPcmSessions() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as Application
        val prefsName = "stereo-session-test"
        val preferences = app.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val file = File.createTempFile("stereo-session-", ".wav", app.cacheDir)
        try {
            inst.context.assets.open("stereo-dsp.wav").use { src ->
                file.outputStream().use { src.copyTo(it) }
            }
            for (mode in SessionAudioProcessing.entries) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                var session: EnginePlayer? = null
                var advanced = false
                try {
                    inst.runOnMainSync {
                        val config = PlayerEngineConfig(
                            httpClient = OkHttpClient.Builder().addInterceptor { error("Local fixture only") }.build(),
                            subtitleDelayUs = { 0L },
                            itemDurationUs = { 12_000_000L },
                            subtitleDelayUsFor = { 0L },
                            scope = scope,
                        )
                        check(config.audioProcessing == SessionAudioProcessing.PRESERVE_OUTPUT)
                        val effective = if (mode == SessionAudioProcessing.PRESERVE_OUTPUT) config
                            else config.copy(audioProcessing = mode)
                        session = ExoEngine(app, AppPreferences(preferences), DeviceCodecs.NONE).create(effective)
                        val engine = requireNotNull(session)
                        check(!engine.stereoPcmProcessedSinceFlush)
                        val player = engine.player as ExoPlayer
                        val requested = (player.trackSelectionParameters as DefaultTrackSelector.Parameters).tunnelingEnabled
                        check(requested == (mode == SessionAudioProcessing.PRESERVE_OUTPUT))
                        player.addAnalyticsListener(object : AnalyticsListener {
                            override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime,
                                playoutStartSystemTimeMs: Long) { advanced = true }
                        })
                        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                        player.playWhenReady = true
                        player.prepare()
                    }
                    val engine = requireNotNull(session)
                    val player = engine.player
                    var passed = false
                    var progress = 0L
                    val deadline = SystemClock.elapsedRealtime() + 25_000
                    while (SystemClock.elapsedRealtime() < deadline) {
                        inst.runOnMainSync {
                            check(player.playerError == null) { "Player error: ${player.playerError?.errorCodeName}" }
                            progress = player.currentPosition
                            passed = player.isPlaying && advanced && progress >= 2000 &&
                                engine.stereoPcmProcessedSinceFlush == (mode != SessionAudioProcessing.PRESERVE_OUTPUT)
                        }
                        if (passed) break
                        Thread.sleep(50)
                    }
                    check(passed) { "Session mode=$mode progress=$progress processed=${engine.stereoPcmProcessedSinceFlush}" }
                    Log.i("eRKVISION.SessionDSP", "PASS session mode=$mode processed=${engine.stereoPcmProcessedSinceFlush} progress_ms=$progress")
                } finally {
                    inst.runOnMainSync { session?.player?.release() }
                    scope.cancel()
                }
            }
        } finally {
            file.delete()
            app.deleteSharedPreferences(prefsName)
        }
    }
}
