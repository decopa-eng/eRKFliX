package dev.jdtech.jellyfin.player.local.engine.exo

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class StereoEnhancementAudioProcessorInstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val format = AudioProcessor.AudioFormat(48000,2,C.ENCODING_PCM_16BIT)

    private fun input(vararg samples: Int): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size*2).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putShort(it.toShort()) }
            flip()
        }

    private fun output(p: StereoEnhancementAudioProcessor, b: ByteBuffer): List<Int> {
        p.queueInput(b)
        check(!b.hasRemaining())
        val out=p.output
        return buildList { while (out.remaining() >= 2) add(out.short.toInt()) }
    }

    @Test fun actualAdapterAndStereoPlayback() {
        for (mode in StereoEnhancement.entries) for (original in listOf(false,true))
            for (channels in listOf(1,2,6,8)) for (encoding in listOf(C.ENCODING_PCM_16BIT,C.ENCODING_PCM_FLOAT,C.ENCODING_AC3)) {
                val p=StereoEnhancementAudioProcessor(mode,original)
                val f=AudioProcessor.AudioFormat(48000,channels,encoding)
                val expected=mode!=StereoEnhancement.OFF && !original && channels==2 && encoding==C.ENCODING_PCM_16BIT
                check((p.configure(f)!=AudioProcessor.AudioFormat.NOT_SET)==expected)
                check(p.isActive==expected)
                p.reset()
            }
        val p=StereoEnhancementAudioProcessor(StereoEnhancement.NIGHT,false)
        check(p.configure(format)==format)
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        check(output(p,input(-32768,16384))==listOf(-16384,8192))
        check(output(p,input(4000,4000))==listOf(2000,2000))
        val incomplete=input(1000)
        check(runCatching { p.queueInput(incomplete) }.isFailure && incomplete.position()==0)
        p.queueEndOfStream()
        check(p.isEnded)
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        check(output(p,input(4000,4000))==listOf(4000,4000))
        p.reset()
        check(!p.isActive)
        Log.i(TAG,"PASS adapter admission lifecycle frame boundaries")
        for ((mode,original) in listOf(
            StereoEnhancement.OFF to false,
            StereoEnhancement.NIGHT to false,
            StereoEnhancement.CENTRE_EMPHASIS to false,
            StereoEnhancement.NIGHT to true,
        )) {
            playback(mode,original)
        }
    }

    private class Probe : TeeAudioProcessor.AudioBufferSink {
        private var valid=false
        private var count=0
        private val samples=ShortArray(48000*8)
        @Synchronized override fun flush(sampleRateHz:Int, channelCount:Int, encoding:Int) {
            valid=sampleRateHz==48000 && channelCount==2 && encoding==C.ENCODING_PCM_16BIT
            count=0
        }
        @Synchronized override fun handleBuffer(buffer:ByteBuffer) {
            if (!valid) return
            val src=buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val n=minOf(src.remaining(),samples.size-count)
            src.get(samples,count,n)
            count+=n
        }
        @Synchronized fun snapshot()=samples.copyOf(count)
    }

    private fun playback(mode:StereoEnhancement, original:Boolean) {
        val file=File.createTempFile("stereo-dsp-", ".wav", inst.targetContext.cacheDir)
        var player:ExoPlayer?=null
        var advanced=false
        try {
            inst.context.assets.open("stereo-dsp.wav").use { source -> file.outputStream().use { source.copyTo(it) } }
            val before=Probe()
            val after=Probe()
            val processor=StereoEnhancementAudioProcessor(mode,original)
            val factory=object:DefaultRenderersFactory(inst.targetContext) {
                override fun buildAudioSink(context:Context, enableFloatOutput:Boolean, enableAudioOutputPlaybackParams:Boolean):AudioSink =
                    DefaultAudioSink.Builder(context).setEnableFloatOutput(false)
                        .setAudioProcessors(arrayOf(TeeAudioProcessor(before),processor,TeeAudioProcessor(after))).build()
            }
            inst.runOnMainSync {
                player=ExoPlayer.Builder(inst.targetContext,factory).build().apply {
                    setAudioAttributes(AudioAttributes.DEFAULT,false)
                    addAnalyticsListener(object:AnalyticsListener {
                        override fun onAudioPositionAdvancing(eventTime:AnalyticsListener.EventTime, playoutStartSystemTimeMs:Long) { advanced=true }
                    })
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    playWhenReady=true
                    prepare()
                }
            }
            val engine=requireNotNull(player)
            var complete=false
            val deadline=SystemClock.elapsedRealtime()+20000
            while(SystemClock.elapsedRealtime()<deadline) {
                inst.runOnMainSync {
                    check(engine.playerError==null)
                    complete=engine.isPlaying && advanced && engine.currentPosition>=2000
                }
                if(complete) break
                Thread.sleep(50)
            }
            check(complete)
            inst.runOnMainSync { engine.pause() }
            val src=before.snapshot()
            val dst=after.snapshot()
            val n=minOf(src.size,dst.size,96000*2)
            check(n>=96000 && n%2==0)
            val expected=src.copyOf(n)
            val admitted=admittedStereoEnhancement(mode,true,2,original)
            StereoPcmEnhancement(48000).process(expected,0,n,admitted)
            check(expected.contentEquals(dst.copyOf(n))) { "PCM mismatch mode=$mode original=$original" }
            val changed=expected.indices.count { expected[it]!=src[it] }
            check(if(admitted==StereoEnhancement.OFF) changed==0 else changed>1000)
            check(src.take(n).any { abs(it.toInt())>20000 })
            Log.i(TAG,"PASS playback mode=$mode original=$original samples=$n changed=$changed")
        } finally {
            inst.runOnMainSync { player?.release() }
            file.delete()
        }
    }
    private companion object { const val TAG="eRKVISION.StereoDSP" }
}
