package dev.jdtech.jellyfin.player.local.domain

import androidx.media3.common.Format
import androidx.media3.common.VideoSize
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class LocalDisplaySessionTest {
    private fun format(w: Int, h: Int, fps: Float = 24f, pixel: Float = 1f) =
        Format.Builder().setWidth(w).setHeight(h).setFrameRate(fps).setPixelWidthHeightRatio(pixel).build()

    @Test fun `local evidence requires selected geometry and actual reported size agreement`() {
        val size = VideoSize(1920,1080)
        assertEquals(LocalDisplayEvidence(24f,DisplayResolution(1920,1080)),
            localDisplayEvidence(listOf(format(1920,1080)),size))
        assertEquals(LocalDisplayEvidence(24f,null),localDisplayEvidence(listOf(format(3840,2160)),size))
        assertEquals(LocalDisplayEvidence(null,null),localDisplayEvidence(emptyList(),size))
    }

    @Test fun `ambiguous sizes and anamorphic or invalid evidence do not request exact resolution`() {
        val size = VideoSize(1920,1080)
        assertNull(localDisplayEvidence(listOf(format(1920,1080),format(1280,720)),size).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080,pixel=1.2f)),size).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080)),VideoSize(1920,1080,1.2f)).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080)),VideoSize.UNKNOWN).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080),format(1920,1080,25f)),size).frameRate)
    }

    @Test fun `foreground lifecycle restores on pause and attaches once on resume`() {
        val calls = mutableListOf<String>()
        val life = LocalDisplayLifetime({calls.add("attach")},{calls.add("detach")},{calls.add("update")})
        life.changed()
        life.foreground(true)
        life.foreground(true)
        life.changed()
        life.foreground(false)
        life.foreground(false)
        life.changed()
        life.foreground(true)
        life.close()
        assertEquals(listOf("attach","update","update","detach","attach","update","detach"),calls)
    }

    @Test fun `closed binding cannot reacquire from late player or lifecycle callbacks`() {
        val calls = mutableListOf<String>()
        val life = LocalDisplayLifetime({calls.add("attach")},{calls.add("detach")},{calls.add("update")})
        life.foreground(true)
        life.close()
        life.close()
        life.changed()
        life.foreground(true)
        assertEquals(listOf("attach","update","detach"),calls)
    }

    @Test fun `never resumed binding does not touch window even on disposal`() {
        val calls = mutableListOf<String>()
        val life = LocalDisplayLifetime({calls.add("attach")},{calls.add("detach")},{calls.add("update")})
        life.close()
        life.foreground(true)
        life.changed()
        assertEquals(emptyList(),calls)
    }
}
