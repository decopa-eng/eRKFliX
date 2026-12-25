package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class DisplayResolutionPolicyTest {
    private val current = DisplayModeCandidate(1,1920,1080,60f)
    private val hd60 = DisplayModeCandidate(2,1280,720,60f)
    private val qhd60 = DisplayModeCandidate(3,2560,1440,60f)
    private val uhd60 = DisplayModeCandidate(4,3840,2160,60f)
    private val uhd24 = DisplayModeCandidate(5,3840,2160,24f)
    private val uhd23976 = DisplayModeCandidate(6,3840,2160,23.976f)
    private val modes = listOf(current,hd60,qhd60,uhd60,uhd24,uhd23976)
    private val uhd = DisplayResolution(3840,2160)

    @Test fun `only known exact square pixel source geometry qualifies`() {
        for (m in modes) assertEquals(DisplayResolution(m.physicalWidth,m.physicalHeight),
            exactDisplayResolution(m.physicalWidth,m.physicalHeight,1f))
        for (r in listOf(0f,-1f,Float.NaN,Float.POSITIVE_INFINITY,1.2f))
            assertNull(exactDisplayResolution(1920,1080,r))
        assertNull(exactDisplayResolution(1920,800,1f))
        assertNull(exactDisplayResolution(4096,2160,1f))
    }

    @Test fun `resolution only preserves refresh and supports all exact modes`() {
        for (m in listOf(current,hd60,qhd60,uhd60))
            assertEquals(m,findExactResolutionMode(modes,current,DisplayResolution(m.physicalWidth,m.physicalHeight),false,null))
        assertNull(findExactResolutionMode(listOf(uhd24,uhd23976),current,uhd,false,24f))
    }

    @Test fun `combined request selects exact resolution and matching cadence`() {
        assertEquals(uhd24,findExactResolutionMode(modes,current,uhd,true,24f))
        assertEquals(uhd23976,findExactResolutionMode(modes,current,uhd,true,23.976f))
        assertNull(findExactResolutionMode(modes,current,uhd,true,null))
        assertNull(findExactResolutionMode(modes,current,uhd,true,Float.NaN))
    }

    @Test fun `missing exact size never falls back to a different size`() {
        assertNull(findExactResolutionMode(listOf(current,hd60),current,uhd,false,24f))
        assertNull(findExactResolutionMode(listOf(current,hd60),current,uhd,true,24f))
        assertNull(findExactResolutionMode(modes,current,null,false,null))
        assertNull(findExactResolutionMode(modes,current,DisplayResolution(4096,2160),false,null))
    }

    @Test fun `invalid modes and ambiguous identities do not get requested`() {
        assertNull(findExactResolutionMode(listOf(uhd60.copy(modeId=0),uhd60.copy(refreshRate=Float.NaN)),current,uhd,false,null))
        assertNull(findExactResolutionMode(modes+uhd24.copy(modeId=4),current,uhd,false,null))
        assertNull(findExactResolutionMode(modes,current.copy(refreshRate=Float.POSITIVE_INFINITY),uhd,false,null))
    }

    @Test fun `exact equal rates choose stable identity regardless of enumeration order`() {
        val alternate=uhd60.copy(modeId=42)
        for (order in listOf(listOf(alternate,uhd60),listOf(uhd60,alternate))) {
            assertEquals(uhd60,findExactResolutionMode(order,current,uhd,false,null))
            assertEquals(alternate,findExactResolutionMode(order,alternate,uhd,false,null))
        }
    }
}
