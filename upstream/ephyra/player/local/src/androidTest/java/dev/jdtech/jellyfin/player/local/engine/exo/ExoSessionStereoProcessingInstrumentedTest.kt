package dev.jdtech.jellyfin.player.local.engine.exo

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.domain.playback.port.DeviceCodecs
import dev.jdtech.jellyfin.player.local.engine.DisplayFixtureActivity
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
        var activity: DisplayFixtureActivity? = null
        val failures = mutableListOf<String>()
        try {
            inst.context.assets.open("stereo-dsp.wav").use { src ->
                file.outputStream().use { src.copyTo(it) }
            }
            // ExoEngine owns real Android audio focus. Keep the test visible and focused,
            // rather than disabling focus and testing a different playback path.
            val window = inst.startActivitySync(Intent(inst.targetContext, DisplayFixtureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as DisplayFixtureActivity
            activity = window
            val visibleDeadline = SystemClock.elapsedRealtime() + 15_000
            var visible = false
            while (SystemClock.elapsedRealtime() < visibleDeadline) {
                inst.runOnMainSync {
                    visible = window.lifecycle.currentState == Lifecycle.State.RESUMED && window.hasWindowFocus()
                }
                if (visible) break
                Thread.sleep(50)
            }
            check(visible) { "Foreground fixture not focused" }
            Log.i("eRKVISION.SessionDSP", "PASS foreground fixture resumed and focused")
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
                    var state = ""
                    var nextLog = 0L
                    val deadline = SystemClock.elapsedRealtime() + 25_000
                    while (SystemClock.elapsedRealtime() < deadline) {
                        inst.runOnMainSync {
                            check(player.playerError == null) { "Player error: ${player.playerError?.errorCodeName}" }
                            progress = player.currentPosition
                            state = "state=${player.playbackState} playWhenReady=${player.playWhenReady} suppression=${player.playbackSuppressionReason} advanced=$advanced selectedAudio=${player.currentTracks.groups.count { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }} focused=${window.hasWindowFocus()}"
                            val now = SystemClock.elapsedRealtime()
                            if (now >= nextLog) {
                                Log.i("eRKVISION.SessionDSP", "DIAG mode=$mode progress=$progress $state")
                                nextLog = now + 1000
                            }
                            passed = player.isPlaying && advanced && progress >= 2000 &&
                                engine.stereoPcmProcessedSinceFlush == (mode != SessionAudioProcessing.PRESERVE_OUTPUT)
                        }
                        if (passed) break
                        Thread.sleep(50)
                    }
                    check(passed) { "Session mode=$mode progress=$progress processed=${engine.stereoPcmProcessedSinceFlush} $state" }
                    Log.i("eRKVISION.SessionDSP", "PASS session mode=$mode processed=${engine.stereoPcmProcessedSinceFlush} progress_ms=$progress")
                } catch (e: Exception) {
                    failures.add(mode.name)
                    Log.e("eRKVISION.SessionDSP", "FAIL session mode=$mode ${e.message?.take(400)}", e)
                } finally {
                    inst.runOnMainSync { session?.player?.release() }
                    scope.cancel()
                }
            }
            check(failures.isEmpty()) { "Session failures: $failures" }
        } finally {
            inst.runOnMainSync { activity?.finish() }
            file.delete()
            app.deleteSharedPreferences(prefsName)
        }
    }
}
