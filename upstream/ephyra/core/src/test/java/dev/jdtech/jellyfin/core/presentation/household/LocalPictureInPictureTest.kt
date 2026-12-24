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
}
