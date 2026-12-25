package dev.jdtech.jellyfin.device

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Bounded Android bitmap decode. Call on an I/O dispatcher; never on the UI
 * thread. Returned bitmap belongs to the caller, who must recycle discarded
 * results. This adapter does not fetch URLs or decide metadata identity. */
class TmdbArtworkDecoder {
    fun decode(bytes: ByteArray, maxEdge: Int = 1280): Bitmap? {
        require(maxEdge in 64..1280)
        if (bytes.isEmpty() || bytes.size > MAX_INPUT_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (bounds.outMimeType !in ALLOWED_MIME ||
            width !in 1..MAX_SOURCE_EDGE || height !in 1..MAX_SOURCE_EDGE ||
            width.toLong() * height > MAX_SOURCE_PIXELS) return null
        var sample = 1
        while ((maxOf(width, height) + sample - 1) / sample > maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
            inMutable = false
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (bitmap.width !in 1..maxEdge || bitmap.height !in 1..maxEdge ||
            bitmap.config != Bitmap.Config.ARGB_8888 ||
            bitmap.allocationByteCount.toLong() > MAX_DECODED_BYTES) {
            bitmap.recycle()
            return null
        }
        return bitmap
    }

    private companion object {
        const val MAX_INPUT_BYTES = 4 * 1024 * 1024
        const val MAX_SOURCE_EDGE = 8192
        const val MAX_SOURCE_PIXELS = 32L * 1024 * 1024
        const val MAX_DECODED_BYTES = 1280L * 1280 * 4
        val ALLOWED_MIME = setOf("image/jpeg", "image/png", "image/webp")
    }
}
