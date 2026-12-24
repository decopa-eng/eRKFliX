package dev.jdtech.jellyfin.player.local.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.player.local.domain.SpeechDetectionFrame
import dev.jdtech.jellyfin.player.local.domain.SpeechSubtitleProposal
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Experimental Android-native model evidence only. No production model or runtime dependency. */
@RunWith(AndroidJUnit4::class)
class NativeSpeechDetectorInstrumentedTest {
    @Test
    fun pinnedModelDiscriminatesGeneratedSpeechOnAndroid() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val model = assets.open("silero_vad_16k_op15.onnx").use { it.readBytes() }
        assertEquals(1250932, model.size)
        val hash = MessageDigest.getInstance("SHA-256").digest(model)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals("59892301a48e373121ff29ef512598b4e5ff7ebba1a461e05d490fb3c21b354b", hash)
        val environment = OrtEnvironment.getEnvironment()
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(1)
            options.setInterOpNumThreads(1)
            environment.createSession(model, options).use { session ->
                assertEquals(setOf("input", "state", "sr"), session.inputNames)
                assertEquals(2, session.outputNames.size)
                fun run(name: String): List<SpeechDetectionFrame> {
                    val pcm = assets.open("$name.pcm").use { it.readBytes() }
                    assertTrue(pcm.size in 32000..640000 && pcm.size % 2 == 0)
                    val shorts = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val signal = FloatArray(shorts.remaining()) { shorts.get() / 32768f }
                    var state = FloatArray(256)
                    var context = FloatArray(64)
                    val frames = ArrayList<SpeechDetectionFrame>()
                    val start = android.os.SystemClock.elapsedRealtime()
                    for (i in 0 until signal.size / 512) {
                        val block = FloatArray(576)
                        context.copyInto(block)
                        signal.copyInto(block, 64, i * 512, (i + 1) * 512)
                        OnnxTensor.createTensor(environment, FloatBuffer.wrap(block), longArrayOf(1, 576)).use { input ->
                            OnnxTensor.createTensor(environment, FloatBuffer.wrap(state), longArrayOf(2, 1, 128)).use { previous ->
                                OnnxTensor.createTensor(environment, LongBuffer.wrap(longArrayOf(16000)), longArrayOf()).use { rate ->
                                    session.run(mapOf("input" to input, "state" to previous, "sr" to rate)).use { result ->
                                        val p = (result[0] as OnnxTensor).floatBuffer
                                        assertEquals(1, p.remaining())
                                        val score = p.get().toDouble()
                                        assertTrue(score.isFinite() && score in 0.0..1.0)
                                        val next = (result[1] as OnnxTensor).floatBuffer
                                        assertEquals(256, next.remaining())
                                        state = FloatArray(256).also { next.get(it) }
                                        assertTrue(state.all { it.isFinite() })
                                        frames += SpeechDetectionFrame(i * 32L, score)
                                    }
                                }
                            }
                        }
                        context = block.copyOfRange(512, 576)
                    }
                    android.util.Log.i("eRKVisionVAD", "$name frames=${frames.size} elapsedMs=${android.os.SystemClock.elapsedRealtime() - start}")
                    return frames
                }
                val negative = listOf("silence", "sine", "chord")
                val positive = listOf("english", "turkish", "mixed")
                for (name in negative + positive) {
                    val frames = run(name)
                    val fraction = frames.count { it.score >= 0.5 }.toDouble() / frames.size
                    android.util.Log.i("eRKVisionVAD", "$name speechFraction=$fraction")
                    if (name in negative) assertTrue("$name: $fraction", fraction <= 0.15)
                    else assertTrue("$name: $fraction", fraction >= 0.25)
                }
                // Exact 10 second contiguous negative-control window on the original model timeline.
                val silence = run("long-silence")
                assertEquals(emptyList<dev.jdtech.jellyfin.player.local.domain.ActivityInterval>(),
                    SpeechSubtitleProposal.speechIntervals(silence, 0L, 10000))
                assertEquals(run("english").map { it.score }, run("english").map { it.score })
            }
        }
    }
}
