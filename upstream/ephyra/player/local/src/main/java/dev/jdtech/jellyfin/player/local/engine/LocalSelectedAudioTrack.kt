package dev.jdtech.jellyfin.player.local.engine

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import dev.jdtech.jellyfin.player.local.domain.SelectedAudioTrackMapping as Mapping
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Capture on the player application thread; resolve off-thread against the
 * same user-selected content URI. Caller must revalidate capture after analysis.
 */
@OptIn(UnstableApi::class)
internal object LocalSelectedAudioTrack {
    data class Snapshot(val signatures: List<Mapping.Signature>, val selectedIndex: Int)

    fun snapshot(tracks: Tracks): Snapshot? {
        val signatures = mutableListOf<Mapping.Signature>()
        val selected = mutableListOf<Int>()
        for (group in tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }) {
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                if (group.isTrackSelected(i)) {
                    if (!group.isTrackSupported(i)) return null
                    selected += signatures.size
                }
                signatures += Mapping.Signature(format.sampleMimeType,format.language,format.sampleRate,format.channelCount)
            }
        }
        return if (selected.size == 1) Snapshot(signatures.toList(),selected.single()) else null
    }

    suspend fun resolve(context: Context, uri: Uri, snapshot: Snapshot): Int? = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") return@withContext null
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context,uri,null)
            val tracks = (0 until extractor.trackCount).mapNotNull { i ->
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") != true) null
                else Mapping.ExtractorTrack(i,Mapping.Signature(mime,f.getString(MediaFormat.KEY_LANGUAGE),
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1,
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1))
            }
            Mapping.resolve(snapshot.signatures,snapshot.selectedIndex,tracks)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally { extractor.release() }
    }
}
