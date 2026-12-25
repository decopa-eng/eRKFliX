package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalPictureInPictureTest {
    @Test
    fun normalLandscapeAndPortraitRatiosArePreserved() {
        assertEquals(1920 to 1080, localPipRatio(1920, 1080))
        assertEquals(1080 to 1920, localPipRatio(1080, 1920))
        assertEquals(100 to 100, localPipRatio(100, 100))
    }

    @Test
    fun extremeRatiosAreBoundedAndUnknownSizeRejected() {
        assertEquals(239 to 100, localPipRatio(10000, 100))
        assertEquals(100 to 239, localPipRatio(100, 10000))
        assertNull(localPipRatio(0, 1080))
        assertNull(localPipRatio(1920, -1))
    }

    @Test
    fun anamorphicPixelRatioDeterminesDisplayGeometry() {
        val pal = requireNotNull(localPipRatio(720,576,64f/45f))
        val ntsc = requireNotNull(localPipRatio(720,480,8f/9f))
        assertEquals(16.0/9.0,pal.first.toDouble()/pal.second,0.00001)
        assertEquals(4.0/3.0,ntsc.first.toDouble()/ntsc.second,0.00001)
    }

    @Test
    fun malformedPixelRatioDoesNotGuessSquarePixels() {
        for (value in listOf(0f,-1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY))
            assertNull(localPipRatio(720,576,value))
    }

    @Test
    fun extremeAnamorphicGeometryClampsWithoutOverflow() {
        assertEquals(239 to 100,localPipRatio(Int.MAX_VALUE,1,Float.MAX_VALUE))
        assertEquals(100 to 239,localPipRatio(1,Int.MAX_VALUE,Float.MIN_VALUE))
    }

    @Test
    fun roundingDoesNotEscapeAndroidAspectRange() {
        for (value in listOf(0.4184101f,0.418414f,2.389999f,2.38999f)) {
            val pair = requireNotNull(localPipRatio(100,100,value))
            val ratio = pair.first.toDouble()/pair.second
            org.junit.Assert.assertTrue(ratio >= 100.0/239.0 && ratio <= 2.39)
        }
    }
}
