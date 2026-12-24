package dev.jdtech.jellyfin.player.local.engine

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray
import dev.jdtech.jellyfin.player.local.domain.SafeSubtitleCues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor

/** Test-only LiteRT execution with independently generated token fixtures.
 * Includes native SentencePiece text/token parity and immutable plain SRT cue plan.
 */
@RunWith(AndroidJUnit4::class)
class NativeSubtitleTranslationInstrumentedTest {
    private fun buffer(tensor: Tensor): ByteBuffer {
        val n = tensor.numBytes()
        require(n in 1..(64 * 1024 * 1024))
        return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
    }
    private fun ints(tensor: Tensor, values: IntArray): ByteBuffer {
        require(tensor.dataType() == DataType.INT32 && values.size == tensor.numElements())
        return buffer(tensor).apply { asIntBuffer().put(values) }
    }
    private fun floats(tensor: Tensor, values: FloatArray): ByteBuffer {
        require(tensor.dataType() == DataType.FLOAT32 && values.size == tensor.numElements())
        return buffer(tensor).apply { asFloatBuffer().put(values) }
    }
    private fun ids(array: JSONArray): IntArray = IntArray(array.length()) { array.getInt(it) }

    @Test
    fun pinnedModelMatchesHostTokenSequencesOnAndroid() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val assets = instrumentation.context.assets
        val config = JSONObject(assets.open("translation-config.json").bufferedReader().use { it.readText() })
        val report = JSONObject(assets.open("translation-fixture.json").bufferedReader().use { it.readText() })
        val cases = report.getJSONArray("cases")
        assertEquals(8, cases.length())
        val eos = config.getInt("eos_token_id")
        val bos = config.getInt("decoder_start_token_id")
        val root = instrumentation.targetContext.cacheDir
        val model = File(root, "erkvision-ci-translation.tflite")
        val spm = File(root, "erkvision-ci-translation.spm")
        val vocab = JSONObject(assets.open("translation-vocab.json").bufferedReader().use { it.readText() })
        val encoder = vocab.keys().asSequence().associateWith { vocab.getInt(it) }
        val decoder = encoder.entries.associate { it.value to it.key }
        assertEquals(encoder.size,decoder.size)
        val sourceCues = (0 until cases.length()).map { i ->
            SafeSubtitleCues.Cue(i+1,1000L+i*4000L,3500L+i*4000L,cases.getJSONObject(i).getString("source"))
        }
        val originalSrt = SafeSubtitleCues.render(sourceCues)
        val translations = mutableListOf<SafeSubtitleCues.Translation>()
        try {
            assets.open("translation-model.tflite").use { input -> model.outputStream().use { input.copyTo(it) } }
            assets.open("translation-source.spm").use { input -> spm.outputStream().use { input.copyTo(it) } }
            require(spm.length() in 1..(4L*1024*1024))
            assertEquals("fe55e84b94d17b424eafba19d1e4815a90b23cd52138b9cdb1072d1b65c9795c",
                MessageDigest.getInstance("SHA-256").digest(spm.readBytes())
                    .joinToString("") { "%02x".format(it.toInt() and 255) })
            assertEquals(20144264L, model.length())
            val digest = MessageDigest.getInstance("SHA-256")
            model.inputStream().use { input ->
                val chunk = ByteArray(65536)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    digest.update(chunk, 0, n)
                }
            }
            assertEquals("6bab379f1f20f8ba927a1494603dcaca25e1882d5f83c2efecfb71060d7ac723",
                digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
            Interpreter(model, Interpreter.Options().setNumThreads(1)).use { interpreter ->
                assertTrue(interpreter.signatureKeys.toSet().containsAll(setOf("encode", "prefill", "decode")))
                fun input(signature: String, name: String) = interpreter.getInputTensorFromSignature(name, signature)
                fun output(signature: String, name: String) = interpreter.getOutputTensorFromSignature(name, signature)
                val seq = input("encode", "input_ids").numElements()
                require(seq in 1..1024)
                val keys = interpreter.getSignatureInputs("prefill").filter { it.contains("kv_cache") }
                require(keys.isNotEmpty() && interpreter.getSignatureInputs("decode").toSet().containsAll(keys))
                require(keys.sumOf { input("prefill", it).numBytes().toLong() } <= 128L * 1024 * 1024)
                fun translate(source: IntArray): List<Int> {
                    require(source.size in 1..minOf(128, seq) && source.last() == eos)
                    val tokens = IntArray(seq)
                    source.copyInto(tokens)
                    val positions = IntArray(seq) { it }
                    val mask = FloatArray(seq) { if (it < source.size) 0f else -1e9f }
                    val hidden = buffer(output("encode", "output_0"))
                    interpreter.runSignature(
                        mapOf(
                            "input_ids" to ints(input("encode", "input_ids"), tokens),
                            "input_pos" to ints(input("encode", "input_pos"), positions),
                            "pad_mask" to floats(input("encode", "pad_mask"), mask),
                        ), mutableMapOf<String, Any>("output_0" to hidden), "encode",
                    )
                    hidden.rewind()
                    // Two reusable cache sets. Initial recurrent state is always zero per cue.
                    var current = keys.associateWith { buffer(input("prefill", it)) }
                    var next = keys.associateWith { buffer(output("prefill", it)) }
                    val generated = mutableListOf<Int>()
                    var token = bos
                    for (step in 0 until 64) {
                        val signature = if (step == 0) "prefill" else "decode"
                        val ins = mutableMapOf<String, Any>(
                            "decoder_input_ids" to ints(input(signature, "decoder_input_ids"), intArrayOf(token)),
                            "decoder_input_pos" to ints(input(signature, "decoder_input_pos"), intArrayOf(step)),
                            "encoder_hidden_states" to hidden.apply { rewind() },
                            "pad_mask" to floats(input(signature, "pad_mask"), mask),
                        )
                        val outs = mutableMapOf<String, Any>()
                        for (key in keys) {
                            val a = current.getValue(key)
                            val b = next.getValue(key)
                            require(a.capacity() == input(signature, key).numBytes())
                            require(b.capacity() == output(signature, key).numBytes())
                            a.rewind()
                            b.rewind()
                            ins[key] = a
                            outs[key] = b
                        }
                        val logits = buffer(output(signature, "logits"))
                        outs["logits"] = logits
                        interpreter.runSignature(ins, outs, signature)
                        logits.rewind()
                        val values = logits.asFloatBuffer()
                        var best = Float.NEGATIVE_INFINITY
                        var bestIndex = -1
                        for (index in 0 until values.remaining()) {
                            val score = values.get(index)
                            require(score.isFinite())
                            if (score > best) { best = score; bestIndex = index }
                        }
                        require(bestIndex >= 0)
                        token = bestIndex
                        generated += token
                        if (token == eos) return generated
                        val swap = current
                        current = next
                        next = swap
                    }
                    error("No EOS within 64 decoder steps")
                }
                for (i in 0..cases.length()) {
                    val row = cases.getJSONObject(i % cases.length())
                    val expected = ids(row.getJSONArray("output_ids")).toList()
                    val start = SystemClock.elapsedRealtime()
                    val source = sourceCues[i % cases.length()]
                    val nativeIds = NativeSentencePiece.encode(spm.absolutePath, source.text.encodeToByteArray())
                        .map { requireNotNull(encoder[it.decodeToString(throwOnInvalidSequence = true)]) } + eos
                    assertEquals(ids(row.getJSONArray("input_ids")).toList(),nativeIds)
                    val actual = translate(nativeIds.toIntArray())
                    assertEquals("synthetic fixture index $i", expected, actual)
                    val pieces = actual.dropLast(1).map { requireNotNull(decoder[it]).encodeToByteArray() }.toTypedArray()
                    val translated = NativeSentencePiece.decode(spm.absolutePath,pieces)
                        .decodeToString(throwOnInvalidSequence = true).trim()
                    assertEquals(row.getString("translation"),translated)
                    if (i < cases.length()) translations += SafeSubtitleCues.Translation(source.id,translated)
                    else assertEquals(translations.first().text,translated)
                    android.util.Log.i("eRKVisionTranslation", "fixture=$i tokens=${actual.size} elapsedMs=${SystemClock.elapsedRealtime() - start}")
                }
            }
            val translated = SafeSubtitleCues.translate(SafeSubtitleCues.parse(originalSrt),translations)
            val result = SafeSubtitleCues.parse(SafeSubtitleCues.render(translated))
            assertEquals(sourceCues.map { Triple(it.id,it.startMs,it.endMs) },result.map { Triple(it.id,it.startMs,it.endMs) })
            assertEquals(sourceCues,SafeSubtitleCues.parse(originalSrt))
            assertEquals(translations.map { it.text },result.map { it.text })
            android.util.Log.i("eRKVisionTranslation","PASS native text to translated SRT, eight preserved cue identities/timestamps")
        } finally {
            spm.delete()
            model.delete()
        }
    }
}
