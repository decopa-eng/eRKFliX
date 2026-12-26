package dev.jdtech.jellyfin.player.local.engine

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.ByteBuffer
import org.junit.Test
import org.junit.runner.RunWith

/** Disposable test APK only. Real decoder context; no fabricated handles. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class FfmpegJniBoundaryInstrumentedTest {
    @Test fun actualBufferContractsAndValidPcm() {
        val type = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder")
        val ctor = type.getDeclaredConstructor(Format::class.java, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        ctor.isAccessible = true
        val instance = ctor.newInstance(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_MLAW)
            .setSampleRate(8000).setChannelCount(1).build(), 2, 2, 64, false)
        val release = type.getDeclaredMethod("release").apply { isAccessible = true }
        try {
            val field = type.getDeclaredField("nativeContext").apply { isAccessible = true }
            val context = field.getLong(instance)
            check(context != 0L)
            val decode = type.getDeclaredMethod("ffmpegDecode", Long::class.javaPrimitiveType,
                ByteBuffer::class.java, Int::class.javaPrimitiveType, SimpleDecoderOutputBuffer::class.java,
                ByteBuffer::class.java, Int::class.javaPrimitiveType).apply { isAccessible = true }
            fun run(name: String, input: ByteBuffer, length: Int, output: ByteBuffer, capacity: Int, expected: Int,
                    holder: SimpleDecoderOutputBuffer = SimpleDecoderOutputBuffer { }) {
                val actual = decode.invoke(instance, context, input, length, holder, output, capacity) as Int
                check(actual == expected) { "$name expected=$expected actual=$actual" }
                Log.i(TAG, "PASS stage=$name result=$actual")
            }
            val input = ByteBuffer.allocateDirect(16)
            val output = ByteBuffer.allocateDirect(32)
            run("negative_input", input, -1, output, 32, -1)
            run("negative_output", input, 16, output, -1, -1)
            run("heap_input", ByteBuffer.allocate(16), 16, output, 32, -1)
            run("heap_output", input, 16, ByteBuffer.allocate(32), 32, -1)
            run("input_capacity", input, 17, output, 32, -1)
            run("output_capacity", input, 16, output, 33, -1)
            run("valid_exact_capacity", input, 16, output, 32, 32)
            val holder = SimpleDecoderOutputBuffer { }
            val small = holder.init(0, 4)
            run("valid_grow", input, 16, small, 4, 32, holder)
            check(requireNotNull(holder.data).capacity() >= 32)
            check(requireNotNull(holder.data).getShort(0).toInt() != 0)
        } finally { release.invoke(instance) }
    }
    private companion object { const val TAG = "eRKVISION.JniBoundary" }
}
