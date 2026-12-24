package dev.jdtech.jellyfin.player.local.engine

import android.content.ContentValues
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LocalSelectedAudioTrackInstrumentedTest {
    @Test
    fun actualMedia3SelectionMapsToTheExpectedDecodedTrack() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME,"erkvision-ci-track-mapping.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE,"audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/eRKVision-CI")
            put(MediaStore.Audio.Media.IS_PENDING,1)
        }))
        var player: ExoPlayer? = null
        try {
            instrumentation.context.assets.open("pcm-two-tracks.m4a").use { source ->
                requireNotNull(resolver.openOutputStream(uri,"w")).use { source.copyTo(it) }
            }
            assertEquals(1,resolver.update(uri,ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING,0)
            },null,null))
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(context).build().apply {
                    playWhenReady = false
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                }
            }
            val engine = requireNotNull(player)
            withTimeout(20_000L) {
                while (true) {
                    var ready = false
                    instrumentation.runOnMainSync {
                        check(engine.playerError == null)
                        ready = engine.playbackState == Player.STATE_READY
                    }
                    if (ready) break
                    delay(100)
                }
            }
            for ((language, aliases) in listOf("eng" to setOf("eng","en"),"tur" to setOf("tur","tr"))) {
                instrumentation.runOnMainSync {
                    val choices = engine.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group ->
                        (0 until group.length).filter { group.getTrackFormat(it).language in aliases }.map { group to it }
                    }
                    val (group,index) = choices.single()
                    engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup,index))
                        .build()
                }
                val selected = withTimeout(15_000L) {
                    var capture: LocalSelectedAudioTrack.Snapshot? = null
                    while (capture == null) {
                        instrumentation.runOnMainSync {
                            val now = LocalSelectedAudioTrack.snapshot(engine.currentTracks)
                            if (now != null && now.signatures[now.selectedIndex].language in aliases) capture = now
                        }
                        if (capture == null) delay(100)
                    }
                    requireNotNull(capture)
                }
                val index = requireNotNull(LocalSelectedAudioTrack.resolve(context,uri,selected))
                val windows = requireNotNull(LocalPcmAnalysis.measure(context,uri,index,10000))
                val active = if (language == "eng") 1000L..4000L else 6000L..9000L
                val silent = if (language == "eng") 6000L..9000L else 1000L..4000L
                val activeWindows = windows.filter { it.startMs in active }
                val silentWindows = windows.filter { it.startMs in silent }
                assertTrue(activeWindows.size >= 28 && activeWindows.all { it.rms in 0.04..0.20 })
                assertTrue(silentWindows.size >= 28 && silentWindows.all { it.rms < 0.005 })
                instrumentation.runOnMainSync { assertEquals(selected,LocalSelectedAudioTrack.snapshot(engine.currentTracks)) }
                android.util.Log.i("eRKVisionTrack","actual selection $language -> extractor $index, measured expected activity")
            }
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            assertEquals(1,resolver.delete(uri,null,null))
        }
    }
}
