package dev.jdtech.jellyfin.player.local.archive

import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.function.BooleanSupplier
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Native Media3 cue delivery, not a visual SubtitleView or full app UI test. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ZipNativeCueInstrumentedTest {
    @Test
    fun selectedArchiveEntryDeliversExactNativeCues() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals(35, Build.VERSION.SDK_INT)
        assertEquals("dev.jdtech.jellyfin.player.local.test", context.packageName)
        val uri = Api28ArchiveFixtureProvider.FIXTURE
        val info = requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!, 0))
        assertEquals(context.packageName, info.packageName)
        assertFalse(info.exported)
        val fixture = File(context.cacheDir, Api28ArchiveFixtureProvider.FILE_NAME)
        assertFalse(fixture.exists())
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "native-cue-ci-",
            PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR)).toFile()
        val stage = File(context.cacheDir, "erkvision-manual-zip-v1")
        val events = ConcurrentLinkedQueue<String>()
        var player: ExoPlayer? = null
        var released = false
        try {
            ZipOutputStream(fixture.outputStream()).use { out ->
                listOf("episode1.srt" to "1\n00:00:01,000 --> 00:00:05,000\nWRONG-ENTRY\n",
                    "episode2.srt" to SECOND).forEach { (name, text) ->
                    out.putNextEntry(ZipEntry(name))
                    out.write(text.toByteArray(Charsets.UTF_8))
                    out.closeEntry()
                }
            }
            val video = root.resolve("synthetic.mp4")
            instrumentation.context.assets.open("zip-cue-ci.mp4").use { input ->
                video.outputStream().use { input.copyTo(it) }
            }
            val selected = requireNotNull(AndroidZipSubtitleImport(context).prepare(
                uri, root, ManualZipSubtitleSession.Encoding.AUTO, 6000, BooleanSupplier { true }
            ) { choices ->
                assertEquals(listOf("episode1.srt", "episode2.srt"), choices.map { it.name })
                choices[1]
            })
            assertEquals(SECOND, File(requireNotNull(selected.uri.path)).readText())
            assertEquals(setOf("owner.lock"), stage.list()?.toSet())
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(context).build().apply {
                    addListener(object : Player.Listener {
                        override fun onCues(cueGroup: CueGroup) {
                            cueGroup.cues.mapNotNull { it.text?.toString() }.forEach { events.add(it) }
                        }
                    })
                    val subtitle = MediaItem.SubtitleConfiguration.Builder(selected.uri)
                        .setId("erkvision-local-sidecar")
                        .setLabel("Synthetic ZIP sidecar")
                        .setMimeType(selected.mimeType)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                    setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(video))
                        .setSubtitleConfigurations(listOf(subtitle)).build())
                    prepare()
                    play()
                }
            }
            val engine = requireNotNull(player)
            var selectedText = false
            withTimeout(30_000) {
                while (true) {
                    var ended = false
                    instrumentation.runOnMainSync {
                        check(engine.playerError == null) { "Native Media3 playback error" }
                        selectedText = selectedText || engine.currentTracks.groups.any { group ->
                            group.type == C.TRACK_TYPE_TEXT && (0 until group.length).any { index ->
                                group.isTrackSelected(index) &&
                                    group.getTrackFormat(index).label == "Synthetic ZIP sidecar"
                            }
                        }
                        ended = engine.playbackState == Player.STATE_ENDED
                    }
                    if (ended) break
                    delay(100)
                }
            }
            assertTrue("Native text track not selected", selectedText)
            val observed = events.toList()
            // Repeated identical callbacks are allowed; no unselected or altered cue.
            assertEquals(listOf(FIRST_CUE, SECOND_CUE), observed.distinct())
            assertEquals(setOf("owner.lock"), stage.list()?.toSet())
        } finally {
            try {
                instrumentation.runOnMainSync { player?.release() }
                released = true
            } finally {
                assertTrue(fixture.delete())
                if (released) assertTrue(root.deleteRecursively())
            }
        }
    }
    private companion object {
        const val FIRST_CUE = "İkinci bölüm, İstanbul."
        const val SECOND_CUE = "Çığ, güneş ve öğle."
        const val SECOND = "1\n00:00:01,000 --> 00:00:02,800\nİkinci bölüm, İstanbul.\n\n2\n00:00:03,200 --> 00:00:05,000\nÇığ, güneş ve öğle.\n"
    }
}
