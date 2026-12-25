package dev.jdtech.jellyfin.player.local.engine

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.View
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.settings.port.PlayerSettings
import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting
import dev.jdtech.jellyfin.domain.playback.model.QualityNetwork
import dev.jdtech.jellyfin.player.local.domain.DisplayModeCandidate
import dev.jdtech.jellyfin.player.local.domain.DisplayRefreshRateManager
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Actual disposable Android Activity callbacks; never shipped in the product APK. */
open class DisplayFixtureActivity : Activity(), LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(View(this))
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }
    override fun onStart() { super.onStart(); registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
    override fun onResume() { super.onResume(); registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    override fun onPause() { registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE); super.onPause() }
    override fun onStop() { registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP); super.onStop() }
    override fun onDestroy() { registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY); super.onDestroy() }
}

/** Distinct component prevents NEW_TASK from simply bringing the first activity forward. */
class DisplayCoverActivity : DisplayFixtureActivity()

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalTvWindowInstrumentedTest {
    private class Settings : PlayerSettings {
        override val backend = "exoplayer"
        override val backgroundAudio = false
        override val autoPlayNext = AutoPlayNextSetting.SERVER
        override val upNextCard = false
        override val trickplay = false
        override var matchRefreshRate = false
        override var matchDisplayResolution = false
        override val directPlayDolbyVision = true
        override val preferredAudioLanguage: String? = null
        override val preferOriginalAudioLanguage = false
        override fun maxBitrate(network: QualityNetwork) = 0
        override fun setMaxBitrate(network: QualityNetwork, bitrate: Int) = Unit
    }
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private fun main(action: () -> Unit) = instrument.runOnMainSync { action() }
    private fun waitFor(label: String, predicate: () -> Boolean) {
        val until = android.os.SystemClock.elapsedRealtime() + 30_000L
        while (android.os.SystemClock.elapsedRealtime() < until) {
            var ready = false
            main { ready = predicate() }
            if (ready) return
            Thread.sleep(100)
        }
        throw AssertionError("Timeout: " + label)
    }
    private fun launch(component: Class<out DisplayFixtureActivity> = DisplayFixtureActivity::class.java): DisplayFixtureActivity =
        instrument.startActivitySync(Intent(instrument.targetContext, component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as DisplayFixtureActivity

    private fun setPreference(activity: DisplayFixtureActivity, id: Int) {
        val attributes = activity.window.attributes
        attributes.preferredDisplayModeId = id
        activity.window.attributes = attributes
    }

    @Test fun realTvWindowAndLocalPlayerLifecycle() {
        val settings = Settings()
        val file = File.createTempFile("tv-window-", ".mp4", instrument.targetContext.cacheDir)
        val drain = HandlerThread("tv-window-fixture").apply { start() }
        val images = AtomicInteger()
        var first: DisplayFixtureActivity? = null
        var cover: DisplayFixtureActivity? = null
        var reader: ImageReader? = null
        var player: ExoPlayer? = null
        var binding: AutoCloseable? = null
        try {
            instrument.context.assets.open("tv-window-avc.mp4").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            val activity = launch().also { first = it }
            waitFor("actual resumed attached TV window") {
                activity.lifecycle.currentState == Lifecycle.State.RESUMED &&
                    activity.window.decorView.isAttachedToWindow && activity.window.decorView.display != null
            }
            var foreign = 0
            main {
                assertEquals(Configuration.UI_MODE_TYPE_TELEVISION,
                    activity.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK)
                val display = requireNotNull(activity.window.decorView.display)
                val current = DisplayModeCandidate(display.mode)
                val supported = display.supportedModes.map { DisplayModeCandidate(it) }
                foreign = current.modeId
                assertTrue(foreign > 0)
                setPreference(activity, 0)
                val manager = DisplayRefreshRateManager(settings)
                manager.attachWindow(activity.window)
                manager.onVideoFrameRateDetected(24f)
                assertEquals(0, activity.window.attributes.preferredDisplayModeId)
                settings.matchRefreshRate = true
                val choice = supported.asSequence().mapNotNull { candidate ->
                    DisplayRefreshRateManager.findBestDisplayMode(supported, current, candidate.refreshRate)
                        ?.takeIf { it.modeId != current.modeId }?.let { candidate.refreshRate to it }
                }.firstOrNull()
                if (choice != null) {
                    manager.onVideoFrameRateDetected(choice.first)
                    assertEquals(choice.second.modeId, activity.window.attributes.preferredDisplayModeId)
                    manager.detachWindow(activity.window)
                    assertEquals(0, activity.window.attributes.preferredDisplayModeId)
                    Log.i(TAG, "OWNED_REQUEST_AND_RESTORE_OBSERVED")
                } else {
                    manager.onVideoFrameRateDetected(current.refreshRate)
                    assertEquals(0, activity.window.attributes.preferredDisplayModeId)
                    manager.detachWindow(activity.window)
                    Log.i(TAG, "OWNED_REQUEST_NOT_OBSERVED_NO_COMPATIBLE_ALTERNATE")
                }
                setPreference(activity, foreign)
                manager.attachWindow(activity.window)
                manager.onVideoFrameRateDetected(24f)
                manager.detachWindow(activity.window)
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
                Log.i(TAG, "PASS actual window default off and foreign preference preserved")
                settings.matchDisplayResolution = true
            }
            val sink = ImageReader.newInstance(640, 360, ImageFormat.PRIVATE, 4).also { reader = it }
            sink.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.use { images.incrementAndGet() }
            }, Handler(drain.looper))
            main {
                player = ExoPlayer.Builder(activity).build().apply {
                    setVideoSurface(sink.surface)
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    playWhenReady = true
                    prepare()
                }
            }
            val engine = requireNotNull(player)
            waitFor("actual selected 720p video and output") {
                check(engine.playerError == null) { "Synthetic playback failed" }
                engine.playbackState == Player.STATE_READY && engine.videoSize.width == 1280 &&
                    engine.videoSize.height == 720 && images.get() >= 5 && engine.currentPosition >= 500
            }
            main {
                binding = bindLocalDisplaySession(engine, activity.window, activity.lifecycle, settings)
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
            }
            val other = launch(DisplayCoverActivity::class.java).also { cover = it }
            assertTrue(other !== activity && other is DisplayCoverActivity)
            waitFor("actual Activity pause/stop") {
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    other.lifecycle.currentState == Lifecycle.State.RESUMED
            }
            main { assertEquals(foreign, activity.window.attributes.preferredDisplayModeId); other.finish() }
            waitFor("actual Activity resume") {
                activity.lifecycle.currentState == Lifecycle.State.RESUMED &&
                    activity.window.decorView.isAttachedToWindow
            }
            main {
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
                engine.stop()
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
                activity.finish()
            }
            waitFor("actual Activity destroy") { activity.lifecycle.currentState == Lifecycle.State.DESTROYED }
            main {
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
                binding?.close()
                binding = null
                assertEquals(foreign, activity.window.attributes.preferredDisplayModeId)
            }
            Log.i(TAG, "PASS local player actual Activity pause resume stop destroy and foreign ownership")
        } finally {
            try {
                main {
                    binding?.close()
                    player?.release()
                    cover?.finish()
                    first?.finish()
                }
            } finally {
                reader?.setOnImageAvailableListener(null, null)
                drain.quitSafely()
                drain.join(5000)
                reader?.close()
                file.delete()
            }
        }
    }

    private companion object { const val TAG = "eRKVISION.TvWindowFixture" }
}
