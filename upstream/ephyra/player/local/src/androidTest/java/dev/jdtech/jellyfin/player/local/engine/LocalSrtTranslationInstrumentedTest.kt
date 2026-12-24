package dev.jdtech.jellyfin.player.local.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.MimeTypes
import android.net.Uri
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import dev.jdtech.jellyfin.player.local.domain.SafeSubtitleCues
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalSrtTranslationInstrumentedTest {
    @Test
    fun actualReusableEngineProducesSeparateTrackWithHostParity()=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val cases=JSONObject(instrumentation.context.assets.open("translation-fixture.json").bufferedReader().use{it.readText()}).getJSONArray("cases")
        val root=File(context.cacheDir,"erkvision-local-subtitles/ci-translation-${System.nanoTime()}")
        require(root.mkdirs())
        try {
            val cues=(0 until cases.length()).map{n->SafeSubtitleCues.Cue(n+1,1000L+n*4000,3500L+n*4000,cases.getJSONObject(n).getString("source"))}
            val text=SafeSubtitleCues.render(cues)
            val file=File(root,"original.srt").apply{writeText(text)}
            val progress=mutableListOf<Pair<Int,Int>>()
            val source=ExternalSubtitle("original","en",Uri.fromFile(file),MimeTypes.APPLICATION_SUBRIP)
            val result=requireNotNull(LocalSrtTranslation.translate(context,source,root){d,t->progress.add(d to t)})
            val translated=SafeSubtitleCues.parse(File(requireNotNull(result.uri.path)).readText())
            assertEquals(text,file.readText())
            assertEquals(cues.map{Triple(it.id,it.startMs,it.endMs)},translated.map{Triple(it.id,it.startMs,it.endMs)})
            assertEquals((0 until cases.length()).map{cases.getJSONObject(it).getString("translation")},translated.map{it.text})
            assertEquals((0..cases.length()).map{it to cases.length()},progress)
            assertEquals("tr",result.language)
            assertFalse(File(root,"translation-work").exists())
        } finally {root.deleteRecursively()}
    }
}
