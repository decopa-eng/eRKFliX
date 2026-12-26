package dev.jdtech.jellyfin.player.local.engine

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Test
import org.junit.runner.RunWith

/** Matched valid-input JNI microbenchmark on the real Android Media3 decoder class. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class FfmpegJniResourceInstrumentedTest {
    private fun muLaw(value: Byte): Short {
        val u = value.toInt().inv() and 255
        val magnitude = (((u and 15) shl 3) + 132) shl ((u and 112) shr 4)
        return (if (u and 128 != 0) 132 - magnitude else magnitude - 132).toShort()
    }
    @Test fun actualMatchedValidPcmResource() {
        val type = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder")
        val ctor = type.getDeclaredConstructor(Format::class.java, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        ctor.isAccessible = true
        val release = type.getDeclaredMethod("release").apply { isAccessible = true }
        val field = type.getDeclaredField("nativeContext").apply { isAccessible = true }
        val decode = type.getDeclaredMethod("ffmpegDecode", Long::class.javaPrimitiveType,
            ByteBuffer::class.java, Int::class.javaPrimitiveType, SimpleDecoderOutputBuffer::class.java,
            ByteBuffer::class.java, Int::class.javaPrimitiveType).apply { isAccessible = true }
        for (samples in listOf(160, 1024, 4096)) {
            val instance = ctor.newInstance(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MLAW)
                .setSampleRate(8000).setChannelCount(1).build(), 2, 2, samples + 64, false)
            try {
                val context = field.getLong(instance)
                check(context != 0L)
                val input = ByteBuffer.allocateDirect(samples + 64).order(ByteOrder.nativeOrder())
                for (i in 0 until input.capacity()) input.put(i, if (i < samples) i.toByte() else 0.toByte())
                val holder = SimpleDecoderOutputBuffer { }
                val output = holder.init(0, samples * 2 + 64).order(ByteOrder.nativeOrder())
                for (i in 0 until output.capacity()) output.put(i, 0x5a.toByte())
                fun decodeOne() {
                    check((decode.invoke(instance, context, input, samples, holder, output, samples * 2) as Int) == samples * 2)
                }
                fun verify() {
                    check(holder.data === output)
                    for (i in 0 until samples) {
                        check(input.get(i) == i.toByte())
                        check(output.getShort(2 * i) == muLaw(i.toByte()))
                    }
                    for (i in samples until input.capacity()) check(input.get(i) == 0.toByte())
                    for (i in samples * 2 until output.capacity()) check(output.get(i) == 0x5a.toByte())
                }
                repeat(2000) { decodeOne() }
                verify()
                val pssBefore = Debug.getPss()
                val heapBefore = Debug.getNativeHeapAllocatedSize()
                val startWall = SystemClock.elapsedRealtimeNanos()
                val startCpu = Debug.threadCpuTimeNanos()
                repeat(20000) { decodeOne() }
                val cpu = Debug.threadCpuTimeNanos() - startCpu
                val wall = SystemClock.elapsedRealtimeNanos() - startWall
                val heapAfter = Debug.getNativeHeapAllocatedSize()
                val pssAfter = Debug.getPss()
                verify()
                check(cpu > 0 && wall > 0 && pssBefore > 0 && pssAfter > 0)
                check(heapBefore >= 0 && heapAfter >= 0)
                Log.i("eRKVISION.JniResource", "PASS resource pid=${Process.myPid()} samples=$samples rounds=20000 cpu_ns=$cpu wall_ns=$wall pss_before=$pssBefore pss_after=$pssAfter heap_before=$heapBefore heap_after=$heapAfter")
            } finally { release.invoke(instance) }
        }
    }
}
