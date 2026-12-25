package dev.jdtech.jellyfin.player.local.engine.exo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoPcmEnhancementTest {
    @Test fun admissionRequiresExplicitModeDecodedStereoAndNoOriginalRequest() {
        for (mode in StereoEnhancement.entries) for (pcm in listOf(false,true))
            for (channels in listOf(0,1,2,6,8)) for (original in listOf(false,true)) {
                assertEquals(if (pcm && channels == 2 && !original) mode else StereoEnhancement.OFF,
                    admittedStereoEnhancement(mode, pcm, channels, original))
            }
    }

    @Test fun offIsBitExactAndRestoresFutureUnprocessedFrames() {
        val source = shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE, 100, -100, 0, 0)
        val output = source.copyOf()
        val processor = StereoPcmEnhancement(48000)
        processor.process(output, 0, output.size, StereoEnhancement.OFF)
        assertArrayEquals(source, output)
        processor.process(output, 0, output.size, StereoEnhancement.NIGHT)
        assertTrue(!source.contentEquals(output))
        val next = source.copyOf()
        processor.process(next, 0, next.size, StereoEnhancement.OFF)
        assertArrayEquals(source, next)
    }

    @Test fun nightLeavesQuietSignalAndLinksStereoPeakCompression() {
        val samples = shortArrayOf(1000,-2000, 24576,-12288, -32768,16384)
        StereoPcmEnhancement(48000).process(samples, 0, samples.size, StereoEnhancement.NIGHT)
        assertArrayEquals(shortArrayOf(1000,-2000,13653,-6826,-16384,8192), samples)
    }

    @Test fun centreEmphasisPreservesMonoAndReducesOpposedSideSignal() {
        val samples = shortArrayOf(12000,12000, 12000,-12000, 12000,0, 32767,32767, -32768,-32768)
        StereoPcmEnhancement(48000).process(samples, 0, samples.size, StereoEnhancement.CENTRE_EMPHASIS)
        assertArrayEquals(shortArrayOf(12000,12000,6000,-6000,9000,3000,32767,32767,-32768,-32768), samples)
    }

    @Test fun processingIsFrameLocalAndChunkInvariant() {
        val source = ShortArray(2048) { ((it * 18313 + 731) and 65535).toShort() }
        for (mode in StereoEnhancement.entries) {
            val whole = source.copyOf()
            val chunks = source.copyOf()
            StereoPcmEnhancement(48000).process(whole, 0, whole.size, mode)
            val chunkProcessor = StereoPcmEnhancement(48000)
            for (offset in chunks.indices step 32) chunkProcessor.process(chunks, offset, 32, mode)
            assertArrayEquals(whole, chunks)
        }
    }

    @Test fun invalidFrameRangesAreRejectedBeforeMutation() {
        val data = shortArrayOf(100,200,300,400)
        for ((offset,count) in listOf(-1 to 2, 0 to -2, 1 to 2, 0 to 3, 4 to 2, 2 to Int.MAX_VALUE)) {
            val before = data.copyOf()
            assertTrue(runCatching { StereoPcmEnhancement(48000).process(data, offset, count, StereoEnhancement.NIGHT) }.isFailure)
            assertArrayEquals(before, data)
        }
        StereoPcmEnhancement(48000).process(data, data.size, 0, StereoEnhancement.NIGHT)
        assertArrayEquals(shortArrayOf(100,200,300,400), data)
    }

    @Test fun bothModesAreBoundedAndChannelSwapSymmetric() {
        val levels = listOf(-32768,-24576,-8193,-8192,-1,0,1,8192,8193,24576,32767)
        for (mode in listOf(StereoEnhancement.NIGHT,StereoEnhancement.CENTRE_EMPHASIS))
            for (l in levels) for (r in levels) {
                val a = shortArrayOf(l.toShort(),r.toShort())
                val b = shortArrayOf(r.toShort(),l.toShort())
                StereoPcmEnhancement(48000).process(a,0,2,mode)
                StereoPcmEnhancement(48000).process(b,0,2,mode)
                assertEquals(a[0],b[1])
                assertEquals(a[1],b[0])
                assertTrue(a.all { kotlin.math.abs(it.toInt()) <= maxOf(kotlin.math.abs(l),kotlin.math.abs(r)) })
            }
    }

    @Test fun nightHoldAndReleaseAreSampleRateBounded() {
        for (rate in listOf(8000,44100,48000,96000,192000)) {
            val p = StereoPcmEnhancement(rate)
            val peak = shortArrayOf(-32768,16384)
            p.process(peak,0,2,StereoEnhancement.NIGHT)
            assertArrayEquals(shortArrayOf(-16384,8192),peak)
            val held = ShortArray(rate/50*2) { 4000 }
            p.process(held,0,held.size,StereoEnhancement.NIGHT)
            assertTrue(held.all { it == 2000.toShort() })
            val released = ShortArray((rate*0.150).toInt()*2) { 4000 }
            p.process(released,0,released.size,StereoEnhancement.NIGHT)
            assertTrue(released.last().toInt() in 3263..3265)
            assertTrue(released.indices.drop(2).all { released[it]>=released[it-2] })
        }
    }

    @Test fun resetAndModeSwitchNeverLeakPreviousGain() {
        val p = StereoPcmEnhancement(48000)
        fun loud() = p.process(shortArrayOf(-32768,32767),0,2,StereoEnhancement.NIGHT)
        fun quiet(mode: StereoEnhancement): ShortArray = shortArrayOf(4000,4000).also {
            p.process(it,0,it.size,mode)
        }
        loud()
        assertArrayEquals(shortArrayOf(2000,2000),quiet(StereoEnhancement.NIGHT))
        p.reset()
        assertArrayEquals(shortArrayOf(4000,4000),quiet(StereoEnhancement.NIGHT))
        loud()
        assertArrayEquals(shortArrayOf(4000,4000),quiet(StereoEnhancement.OFF))
        assertArrayEquals(shortArrayOf(4000,4000),quiet(StereoEnhancement.NIGHT))
        loud()
        assertArrayEquals(shortArrayOf(4000,4000),quiet(StereoEnhancement.CENTRE_EMPHASIS))
        assertArrayEquals(shortArrayOf(4000,4000),quiet(StereoEnhancement.NIGHT))
    }

    @Test fun invalidSampleRatesFailAndEmptyInputPreservesState() {
        for (rate in listOf(Int.MIN_VALUE,0,7999,192001,Int.MAX_VALUE)) {
            assertTrue(runCatching { StereoPcmEnhancement(rate) }.isFailure)
        }
        val p = StereoPcmEnhancement(48000)
        p.process(shortArrayOf(-32768,32767),0,2,StereoEnhancement.NIGHT)
        p.process(shortArrayOf(),0,0,StereoEnhancement.OFF)
        val quiet=shortArrayOf(4000,4000)
        p.process(quiet,0,2,StereoEnhancement.NIGHT)
        assertArrayEquals(shortArrayOf(2000,2000),quiet)
    }
}
