package dev.jdtech.jellyfin.player.local.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import dev.jdtech.jellyfin.player.core.domain.models.LocalSubtitleProposal
import dev.jdtech.jellyfin.player.local.domain.*
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlinx.coroutines.*

/** Experimental local-only analysis. No network, microphone or persisted waveform. */
@OptIn(UnstableApi::class)
internal object LocalSubtitleAnalysis {
    const val ASSET = "erkvision/silero_vad_16k_op15.onnx"
    private const val HASH = "59892301a48e373121ff29ef512598b4e5ff7ebba1a461e05d490fb3c21b354b"
    private const val WINDOW = 40_000

    suspend fun propose(context: Context,uri: Uri,subtitle: ExternalSubtitle,tracks: Tracks,
        positionMs: Long,durationMs: Long): LocalSubtitleProposal? {
        fun reject(stage: String): LocalSubtitleProposal? {
            if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
                android.util.Log.d("eRKVisionAlignment",stage)
            return null
        }
        if (uri.scheme != "content" || subtitle.uri.scheme != "file" ||
            subtitle.mimeType != MimeTypes.APPLICATION_SUBRIP || durationMs !in WINDOW.toLong()..43_200_000L ||
            positionMs !in 0L..durationMs) return reject("media-eligibility")
        val selectedText = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { g ->
            (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) }
        }
        if (selectedText.size != 1 || selectedText.single().id != "1:erkvision-local-sidecar") return reject("selected-sidecar-identity")
        val audio = LocalSelectedAudioTrack.snapshot(tracks) ?: return reject("audio-selection")
        val sig = audio.signatures[audio.selectedIndex]
        val start = ((positionMs-WINDOW/2).coerceIn(0L,durationMs-WINDOW)/100)*100
        var stage = "subtitle-read"
        return try {
            withTimeoutOrNull(45_000L) {
                val cues = withContext(Dispatchers.IO) {
                    val root = File(context.cacheDir,"erkvision-local-subtitles").canonicalFile
                    val file = File(requireNotNull(subtitle.uri.path)).canonicalFile
                    require(file.parentFile?.parentFile == root && file.isFile && file.length() in 1L..(2L*1024*1024))
                    val bytes = file.inputStream().use { stream ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count == -1) break
                            require(count > 0 && output.size() + count <= 2*1024*1024)
                            output.write(buffer,0,count)
                        }
                        output.toByteArray().also { require(it.isNotEmpty()) }
                    }
                    SafeSubtitleCues.parse(bytes.decodeToString(throwOnInvalidSequence=true))
                        .filter { it.endMs > start && it.startMs < start+WINDOW }
                        .map { ActivityInterval(it.startMs,it.endMs) }
                }
                stage = "audio-mapping"
                val index = LocalSelectedAudioTrack.resolve(context,uri,audio) ?: return@withTimeoutOrNull reject(stage)
                stage = "pcm-decoder"
                val capture = PcmSpeechInput(WINDOW,sig.sampleRate,sig.channels)
                try {
                    if (LocalPcmAnalysis.measure(context,uri,index,WINDOW,startMs=start,speechInput=capture) {
                        reject("decoder:"+it.substringBefore(" "))
                    } == null) return@withTimeoutOrNull reject(stage)
                    stage = "pcm-coverage"
                    val pcm = withContext(Dispatchers.Default) { capture.finish() } ?: return@withTimeoutOrNull reject(stage)
                    try {
                        stage = "speech-inference"
                        val frames = detect(context,pcm,start)
                        stage = "alignment-confidence"
                        val estimate = SpeechSubtitleProposal.estimate(cues,frames,start,WINDOW,5000)
                            ?: return@withTimeoutOrNull reject(stage)
                        LocalSubtitleProposal(estimate.delayMs.toLong(),estimate.overlapScore,estimate.peakMargin)
                    } finally { pcm.fill(0) }
                } finally { capture.clear() }
            } ?: reject("no-proposal:"+stage)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { reject("exception:"+stage) }
        catch (_: LinkageError) { reject("native-linkage:"+stage) }
    }

    private suspend fun detect(context: Context,pcm: ShortArray,start: Long): List<SpeechDetectionFrame> =
        withContext(Dispatchers.Default) {
            require(pcm.size == WINDOW*16)
            val model = context.assets.open(ASSET).use { input ->
                val data = ByteArray(1250932)
                var n = 0
                while (n < data.size) {
                    val count = input.read(data,n,data.size-n)
                    require(count > 0)
                    n += count
                }
                require(input.read() == -1)
                data
            }
            require(MessageDigest.getInstance("SHA-256").digest(model)
                .joinToString("") { "%02x".format(it.toInt() and 255) } == HASH)
            val env = OrtEnvironment.getEnvironment()
            val frames = ArrayList<SpeechDetectionFrame>(pcm.size/512)
            var state = FloatArray(256)
            val block = FloatArray(576)
            try {
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(1)
                    options.setInterOpNumThreads(1)
                    env.createSession(model,options).use { session ->
                        require(session.inputNames == setOf("input","state","sr") && session.outputNames.size == 2)
                        OnnxTensor.createTensor(env,LongBuffer.wrap(longArrayOf(16000)),longArrayOf()).use { rate ->
                            for (i in 0 until pcm.size/512) {
                                currentCoroutineContext().ensureActive()
                                for (j in 0 until 512) block[64+j] = pcm[i*512+j]/32768f
                                OnnxTensor.createTensor(env,FloatBuffer.wrap(block),longArrayOf(1,576)).use { input ->
                                    OnnxTensor.createTensor(env,FloatBuffer.wrap(state),longArrayOf(2,1,128)).use { previous ->
                                        session.run(mapOf("input" to input,"state" to previous,"sr" to rate)).use { output ->
                                            val prob = (output[0] as OnnxTensor).floatBuffer
                                            require(prob.remaining() == 1)
                                            val score = prob.get().toDouble()
                                            require(score.isFinite() && score in 0.0..1.0)
                                            val next = (output[1] as OnnxTensor).floatBuffer
                                            require(next.remaining() == state.size)
                                            val fresh = FloatArray(256).also { next.get(it) }
                                            require(fresh.all { it.isFinite() })
                                            state.fill(0f)
                                            state = fresh
                                            frames += SpeechDetectionFrame(start+i*32L,score)
                                        }
                                    }
                                }
                                block.copyInto(block,0,512,576)
                            }
                        }
                    }
                }
                frames
            } finally { model.fill(0); state.fill(0f); block.fill(0f) }
        }
}
