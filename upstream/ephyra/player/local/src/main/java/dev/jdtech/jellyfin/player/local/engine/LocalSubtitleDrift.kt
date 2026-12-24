package dev.jdtech.jellyfin.player.local.engine

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import dev.jdtech.jellyfin.player.local.domain.*
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.*

/** Experimental native multi-window analysis and separate SRT materialization.
 * Caller must capture tracks on player thread, hold playback paused, and
 * revalidate exact player/source/selection before adding any returned track.
 * This function never changes player state or overwrites the original. */
internal object LocalSubtitleDrift {
    private const val MAX_BYTES=2*1024*1024
    private fun bounded(file:File):ByteArray {
        require(file.isFile && file.length() in 1L..MAX_BYTES.toLong())
        return file.inputStream().use{input->
            val out=java.io.ByteArrayOutputStream()
            val chunk=ByteArray(8192)
            while(true){
                val n=input.read(chunk)
                if(n==-1)break
                require(n>0 && out.size()+n<=MAX_BYTES)
                out.write(chunk,0,n)
            }
            out.toByteArray().also{require(it.isNotEmpty())}
        }
    }

    suspend fun correct(context:Context,uri:Uri,original:ExternalSubtitle,tracks:Tracks,
        durationMs:Long,sessionRoot:File,progress:(Int,Int)->Unit):ExternalSubtitle?=withContext(Dispatchers.IO){
        if(uri.scheme!="content"||original.uri.scheme!="file"||original.mimeType!=MimeTypes.APPLICATION_SUBRIP)
            return@withContext null
        var pending:File?=null
        try {
            val allowed=File(context.cacheDir,"erkvision-local-subtitles").canonicalFile
            val root=sessionRoot.canonicalFile
            val source=File(requireNotNull(original.uri.path)).canonicalFile
            val target=File(root,"erkvision-drift-corrected.srt")
            require(root.parentFile==allowed && source.parentFile==root && root.isDirectory &&
                source!=target.canonicalFile && !target.exists())
            val bytes=bounded(source)
            val cues=SafeSubtitleCues.parse(bytes.decodeToString(throwOnInvalidSequence=true))
            val centers=SubtitleDriftWindows.centers(cues,durationMs) ?: return@withContext null
            val corrected=withTimeoutOrNull(240_000L){
                val anchors=ArrayList<SubtitleDelayAnchor>(centers.size)
                progress(0,centers.size)
                for(center in centers){
                    currentCoroutineContext().ensureActive()
                    require(bounded(source).contentEquals(bytes))
                    // Same exact selected Media3 sidecar/audio mapping, PCM decoder,
                    // pinned VAD and confidence checks as accepted constant proposal.
                    val proposal=LocalSubtitleAnalysis.propose(context,uri,original,tracks,center,durationMs)
                        ?:return@withTimeoutOrNull null
                    anchors+=SubtitleDelayAnchor(center,SubtitleAlignment(proposal.delayMs.toInt(),
                        proposal.overlapScore,proposal.peakMargin))
                    progress(anchors.size,centers.size)
                }
                SafeSubtitleCues.correctDrift(cues,anchors,durationMs)
            }?:return@withContext null
            val output=SafeSubtitleCues.render(corrected).encodeToByteArray()
            require(output.size in 1..MAX_BYTES && bounded(source).contentEquals(bytes))
            currentCoroutineContext().ensureActive()
            val tmp=Files.createTempFile(root.toPath(),".drift-",".pending").toFile()
            pending=tmp
            FileOutputStream(tmp).use{it.write(output);it.fd.sync()}
            currentCoroutineContext().ensureActive()
            require(!target.exists() && bounded(source).contentEquals(bytes))
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE)
            ExternalSubtitle("Timing corrected",original.language,Uri.fromFile(target),MimeTypes.APPLICATION_SUBRIP)
        }catch(e:CancellationException){throw e}
        catch(_:Exception){null}
        catch(_:LinkageError){null}
        finally{pending?.delete()}
    }
}
