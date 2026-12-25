package dev.jdtech.jellyfin.player.local.engine

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class LocalVideoTelemetryTest {
    @Test fun `renderer names are bounded and never admit paths or newlines`() {
        assertEquals("c2.goldfish.h264.decoder", safeDecoderName("c2.goldfish.h264.decoder"))
        for (name in listOf("", "a".repeat(129), "content://media/42", "foo\nbar", "private name"))
            assertNull(safeDecoderName(name))
    }

    @Test fun `renderer counts preserve actual zero and reject invalid values`() {
        assertEquals(LocalRendererCounts(0,0,0,0), LocalRendererCounts.from(0,0,0,0))
        assertEquals(LocalRendererCounts(100,3,8,2), LocalRendererCounts.from(100,3,8,2))
        assertNull(LocalRendererCounts.from(-1,0,0,0))
        assertNull(LocalRendererCounts.from(100,3,8,4))
    }

    @Test fun `startup is separate from requested post frame buffering`() {
        val t = LocalBufferObservation()
        t.observe(100,true)
        t.observe(150,true)
        t.observe(200,false)
        t.firstFrame(250)
        t.observe(300,false)
        t.observe(400,true)
        t.observe(450,true)
        t.observe(500,false)
        t.observe(600,true)
        assertEquals(LocalBufferSnapshot(150,2,150), t.finish(650))
    }

    @Test fun `no frame or invalid clock is unknown not zero`() {
        val absent = LocalBufferObservation()
        absent.observe(10,true)
        assertEquals(LocalBufferSnapshot(null,null,null), absent.finish(20))
        val reversed = LocalBufferObservation()
        reversed.firstFrame(10)
        reversed.observe(9,true)
        assertEquals(LocalBufferSnapshot(null,null,null), reversed.finish(20))
    }

    @Test fun `first frame without observed buffering has unknown startup`() {
        val t = LocalBufferObservation()
        t.firstFrame(20)
        t.observe(30,false)
        assertEquals(LocalBufferSnapshot(null,0,0), t.finish(40))
    }

    @Test fun `paused buffering closes interval and terminal snapshot cannot change`() {
        val t = LocalBufferObservation()
        t.firstFrame(100)
        t.observe(200,true)
        t.observe(300,false)
        t.observe(500,false)
        val end = t.finish(600)
        assertEquals(LocalBufferSnapshot(null,1,100), end)
        t.observe(700,true)
        assertEquals(end,t.finish(900))
    }

    @Test fun `startup buffering still present at first frame is not a post frame stall`() {
        val t = LocalBufferObservation()
        t.observe(10,true)
        t.firstFrame(20)
        t.observe(21,true)
        t.observe(30,false)
        t.observe(40,true)
        t.observe(60,false)
        assertEquals(LocalBufferSnapshot(10,1,20), t.finish(70))
    }

    @Test fun `unobserved transition out of startup is not a measured zero`() {
        val t = LocalBufferObservation()
        t.observe(10,true)
        t.firstFrame(20)
        assertEquals(LocalBufferSnapshot(10,null,null), t.finish(30))
    }

    @Test fun `decoder and reported geometry is bounded and unknown stays unknown`() {
        for ((w,h) in listOf(640 to 360,1280 to 720,1920 to 1080,2560 to 1440,3840 to 2160))
            assertEquals("${w}x${h}",videoDimensionsEvidence(w,h))
        for ((w,h) in listOf(0 to 720,1280 to 0,-1 to 1080,1920 to -1,32769 to 720,720 to Int.MAX_VALUE))
            assertNull(videoDimensionsEvidence(w,h))
    }
}
