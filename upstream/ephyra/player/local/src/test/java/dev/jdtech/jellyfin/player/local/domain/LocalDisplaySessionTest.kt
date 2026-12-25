package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class LocalDisplaySessionTest {
    private fun format(w: Int, h: Int, fps: Float = 24f, pixel: Float = 1f) =
        LocalSelectedVideo(LocalVideoGeometry(w,h,pixel),fps)

    @Test fun `local evidence requires selected geometry and actual reported size agreement`() {
        val size = LocalVideoGeometry(1920,1080,1f)
        assertEquals(LocalDisplayEvidence(24f,DisplayResolution(1920,1080)),
            localDisplayEvidence(listOf(format(1920,1080)),size))
        assertEquals(LocalDisplayEvidence(24f,null),localDisplayEvidence(listOf(format(3840,2160)),size))
        assertEquals(LocalDisplayEvidence(null,null),localDisplayEvidence(emptyList(),size))
    }

    @Test fun `ambiguous sizes and anamorphic or invalid evidence do not request exact resolution`() {
        val size = LocalVideoGeometry(1920,1080,1f)
        assertNull(localDisplayEvidence(listOf(format(1920,1080),format(1280,720)),size).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080,pixel=1.2f)),size).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080)),LocalVideoGeometry(1920,1080,1.2f)).resolution)
        assertNull(localDisplayEvidence(listOf(format(1920,1080)),LocalVideoGeometry(0,0,1f)).resolution)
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

    @Test fun `display eligibility rejects every stale or unavailable playback combination`() {
        val values = listOf(false, true)
        for (media in values) for (terminal in values) for (disabled in values) for (error in values) {
            val eligible = displayPlaybackEligible(media, terminal, disabled, error)
            assertEquals(media && !terminal && !disabled && !error, eligible)
        }
    }

    @Test fun `error releases the owned display request and only clean recovery can reacquire`() {
        val lease = DisplayModePreferenceLease()
        var preference = 0
        val writes = mutableListOf<Int>()
        fun write(value: Int) { preference = value; writes.add(value) }
        fun reconcile(error: Boolean, terminal: Boolean = false) {
            if (displayPlaybackEligible(true, terminal, false, error))
                lease.reconcile(preference, 6, 1, ::write)
            else lease.restore(preference, ::write)
        }
        assertTrue(displayPlaybackEligible(true, false, false, false))
        reconcile(false)
        reconcile(true)
        reconcile(true)
        reconcile(false, terminal = true)
        assertFalse(displayPlaybackEligible(true, false, false, true))
        assertEquals(listOf(6, 0), writes)
        reconcile(false)
        assertEquals(listOf(6, 0, 6), writes)
    }
}
