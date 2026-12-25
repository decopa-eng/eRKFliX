package dev.jdtech.jellyfin.database

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jdtech.jellyfin.device.TmdbArtworkDecoder
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TmdbArtworkDecoderInstrumentedTest {
    private val decoder = TmdbArtworkDecoder()

    private fun image(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(60, 100, 180))
            return ByteArrayOutputStream().use {
                check(bitmap.compress(format, 90, it))
                it.toByteArray()
            }
        } finally { bitmap.recycle() }
    }

    @Test fun realJpegPngWebpDecodeAndSample() {
        @Suppress("DEPRECATION")
        val formats = listOf(Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.WEBP)
        for (format in formats) {
            val bytes = image(2400, 1200, format)
            val bitmap = requireNotNull(decoder.decode(bytes, 1024))
            try {
                assertTrue(bitmap.width in 1..1024)
                assertTrue(bitmap.height in 1..1024)
                assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
                assertTrue(bitmap.allocationByteCount <= 1280 * 1280 * 4)
                assertTrue(kotlin.math.abs(bitmap.width.toDouble() / bitmap.height - 2.0) < .02)
            } finally { bitmap.recycle() }
        }
    }

    @Test fun invalidInputAndOversizeSourceRejected() {
        assertNull(decoder.decode(ByteArray(0)))
        assertNull(decoder.decode(byteArrayOf(-1, -40, -1, 1, 2)))
        assertNull(decoder.decode(ByteArray(4 * 1024 * 1024 + 1)))
        assertNull(decoder.decode(image(8193, 8, Bitmap.CompressFormat.PNG)))
    }

    @Test fun smallArtworkNotUpscaledAndInvalidTargetRejected() {
        val bytes = image(64, 32, Bitmap.CompressFormat.PNG)
        val bitmap = requireNotNull(decoder.decode(bytes, 1280))
        try {
            assertEquals(64, bitmap.width)
            assertEquals(32, bitmap.height)
        } finally { bitmap.recycle() }
        assertTrue(runCatching { decoder.decode(bytes, 1281) }.isFailure)
        assertTrue(runCatching { decoder.decode(bytes, 0) }.isFailure)
    }
}
