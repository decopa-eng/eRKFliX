package dev.jdtech.jellyfin.player.local.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import dev.jdtech.jellyfin.player.local.domain.PcmActivityWindows
import dev.jdtech.jellyfin.player.local.domain.PcmWindow
import dev.jdtech.jellyfin.player.local.domain.PcmSpeechInput
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Experimental analysis-only decoder. No microphone, audio sink, server request or playback changes.
 * The caller must supply the exact selected extractor track; no first-track guessing.
 * Returned windows always use absolute original media timestamps. Missing coverage is never padded.
 */
internal object LocalPcmAnalysis {
    suspend fun measure(
        context: Context,
        uri: Uri,
        trackIndex: Int,
        durationMs: Int,
        startMs: Long = 0L,
        speechInput: PcmSpeechInput? = null,
        diagnostic: (String) -> Unit = {},
    ): List<PcmWindow>? = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        require(durationMs in 10_000..60_000 && durationMs % 100 == 0)
        require(startMs in 0L..43_200_000L && startMs % 100L == 0L)
        require(startMs + durationMs <= 43_200_000L)
        require(speechInput == null || speechInput.durationMs == durationMs)
        val startUs = startMs * 1000L
        val endUs = startUs + durationMs.toLong() * 1000
        val earliestUs = startUs - 1_000_000L
        val deadline = SystemClock.elapsedRealtime() + 30_000
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var stage = "open"
        fun reject(reason: String): List<PcmWindow>? {
            diagnostic(reason)
            return null
        }
        try {
            extractor.setDataSource(context, uri, null)
            if (trackIndex !in 0 until extractor.trackCount) return@withContext reject("invalid-track")
            val input = extractor.getTrackFormat(trackIndex)
            val mime = input.getString(MediaFormat.KEY_MIME) ?: return@withContext reject("missing-mime")
            if (!mime.startsWith("audio/")) return@withContext reject("not-audio")
            stage = "configure"
            extractor.selectTrack(trackIndex)
            if (startUs > 0L) {
                // Allow a short decoder warm-up; reject unsupported or remote seek
                // behavior through the same coverage/preroll checks as the origin.
                extractor.seekTo((startUs - 200_000L).coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(input, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sampleRate = 0
            var channels = 0
            var accumulator: PcmActivityWindows? = null
            var inputCount = 0
            var firstInputUs: Long? = null
            var lastInputUs: Long? = null
            var outputCount = 0
            var outputFrames = 0L
            var firstOutputUs: Long? = null
            var lastOutputUs: Long? = null
            var eosInputUs: Long? = null

            while (!outputDone) {
                ensureActive()
                if (SystemClock.elapsedRealtime() >= deadline) return@withContext reject("deadline")
                stage = "input"
                if (!inputDone) {
                    val slot = decoder.dequeueInputBuffer(10_000)
                    if (slot >= 0) {
                        val pts = extractor.sampleTime
                        // A selected AAC sample may have negative PTS due to
                        // encoder priming. Only an absent sample is extractor EOS.
                        val sampleTrack = extractor.sampleTrackIndex
                        if (sampleTrack < 0 || pts >= endUs) {
                            decoder.queueInputBuffer(slot, 0, 0, endUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosInputUs = pts
                            inputDone = true
                        } else {
                            if (sampleTrack != trackIndex || pts < earliestUs) {
                                return@withContext reject("input-track-or-preroll")
                            }
                            if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0) return@withContext reject("encrypted")
                            val buffer = decoder.getInputBuffer(slot) ?: return@withContext reject("missing-input-buffer")
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0 || size > buffer.capacity()) return@withContext reject("input-size")
                            decoder.queueInputBuffer(slot, 0, size, pts, 0)
                            inputCount++
                            if (firstInputUs == null) firstInputUs = pts
                            lastInputUs = pts
                            extractor.advance()
                        }
                    }
                }

                stage = "output"
                when (val slot = decoder.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = decoder.outputFormat
                        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val count = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        if (encoding != AudioFormat.ENCODING_PCM_16BIT ||
                            rate !in 8_000..192_000 || count !in 1..8) return@withContext reject("unsupported-output-format")
                        if (accumulator != null && (rate != sampleRate || count != channels)) return@withContext reject("output-format-changed")
                        if (speechInput != null && (rate != speechInput.sampleRate || count != speechInput.channels)) return@withContext reject("unsupported-speech-input-format")
                        sampleRate = rate
                        channels = count
                        if (accumulator == null) accumulator = PcmActivityWindows(durationMs, rate, count)
                    }
                    else -> if (slot >= 0) {
                        try {
                            if (info.size > 0 && info.presentationTimeUs < endUs &&
                                info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                val sink = accumulator ?: return@withContext reject("missing-output-format")
                                if (info.presentationTimeUs < earliestUs || info.size % (2 * channels) != 0 ||
                                    info.size > sampleRate * channels * 2) return@withContext reject("output-frame-size-or-timestamp")
                                val buffer = decoder.getOutputBuffer(slot)?.duplicate()?.order(ByteOrder.nativeOrder())
                                    ?: return@withContext reject("missing-output-buffer")
                                if (info.offset < 0 || info.size > buffer.capacity() - info.offset) return@withContext reject("output-buffer-bounds")
                                buffer.limit(info.offset + info.size)
                                buffer.position(info.offset)
                                val samples = ShortArray(info.size / 2)
                                buffer.asShortBuffer().get(samples)
                                stage = "accumulate"
                                sink.add(samples, info.presentationTimeUs - startUs)
                                speechInput?.add(samples, info.presentationTimeUs - startUs)
                                outputCount++
                                outputFrames += samples.size / channels
                                if (firstOutputUs == null) firstOutputUs = info.presentationTimeUs
                                lastOutputUs = info.presentationTimeUs
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            decoder.releaseOutputBuffer(slot, false)
                        }
                    }
                }
            }
            // Missing timeline evidence must not become silent speech-detector input.
            val windows = accumulator?.finish() ?: return@withContext reject("no-pcm")
            if (windows.size < durationMs / 100 * 0.9) {
                // Numeric timeline evidence only, no media contents, URI or identity.
                reject("insufficient-coverage windows=${windows.size}/${durationMs / 100}" +
                    " inputCount=$inputCount firstInputUs=$firstInputUs lastInputUs=$lastInputUs eosInputUs=$eosInputUs" +
                    " outputCount=$outputCount outputFrames=$outputFrames firstOutputUs=$firstOutputUs lastOutputUs=$lastOutputUs" +
                    " sampleRate=$sampleRate channels=$channels")
            } else windows.map { it.copy(startMs = it.startMs + startMs) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            reject("exception-$stage-" + error.javaClass.simpleName)
        } finally {
            codec?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            runCatching { extractor.release() }
        }
    }
}
