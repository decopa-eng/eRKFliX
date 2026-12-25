package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class DisplayRefreshRateManagerTest {

    private val mode1080p60 =
        DisplayModeCandidate(
            modeId = 1,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 60.0f,
        )
    private val mode1080p59 =
        DisplayModeCandidate(
            modeId = 2,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 59.94006f,
        )
    private val mode1080p50 =
        DisplayModeCandidate(
            modeId = 3,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 50.0f,
        )
    private val mode1080p30 =
        DisplayModeCandidate(
            modeId = 4,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 30.0f,
        )
    private val mode1080p25 =
        DisplayModeCandidate(
            modeId = 5,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 25.0f,
        )
    private val mode1080p24 =
        DisplayModeCandidate(
            modeId = 6,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 24.0f,
        )
    private val mode1080p23 =
        DisplayModeCandidate(
            modeId = 7,
            physicalWidth = 1920,
            physicalHeight = 1080,
            refreshRate = 23.976025f,
        )

    private val mode4k60 =
        DisplayModeCandidate(
            modeId = 10,
            physicalWidth = 3840,
            physicalHeight = 2160,
            refreshRate = 60.0f,
        )
    private val mode4k24 =
        DisplayModeCandidate(
            modeId = 11,
            physicalWidth = 3840,
            physicalHeight = 2160,
            refreshRate = 24.0f,
        )

    private val allModes =
        listOf(
            mode1080p60,
            mode1080p59,
            mode1080p50,
            mode1080p30,
            mode1080p25,
            mode1080p24,
            mode1080p23,
        )

    @Test
    fun `23_976 fps film matches 23_976 Hz if available`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 23.976f,
            )
        assertEquals(mode1080p23.modeId, result?.modeId)
    }

    @Test
    fun `23_976 fps film switches to 24 Hz if 23_976 is not available`() {
        val modes = listOf(mode1080p60, mode1080p50, mode1080p24)
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = modes,
                currentMode = mode1080p60,
                targetFrameRate = 23.976f,
            )
        assertEquals(mode1080p24.modeId, result?.modeId)
    }

    @Test
    fun `24 fps film matches 24 Hz`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 24.0f,
            )
        assertEquals(mode1080p24.modeId, result?.modeId)
    }

    @Test
    fun `50 fps material switches to 50 Hz`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 50.0f,
            )
        assertEquals(mode1080p50.modeId, result?.modeId)
    }

    @Test
    fun `25 fps material matches 50 Hz on TV lacking 25 Hz`() {
        val modes = listOf(mode1080p60, mode1080p50, mode1080p24)
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = modes,
                currentMode = mode1080p60,
                targetFrameRate = 25.0f,
            )
        assertEquals(mode1080p50.modeId, result?.modeId)
    }

    @Test
    fun `25 fps material matches 25 Hz when available`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 25.0f,
            )
        assertEquals(mode1080p25.modeId, result?.modeId)
    }

    @Test
    fun `59_94 fps matches 59_94 Hz when available`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 59.94f,
            )
        assertEquals(mode1080p59.modeId, result?.modeId)
    }

    @Test
    fun `60 fps matches 60 Hz`() {
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = allModes,
                currentMode = mode1080p60,
                targetFrameRate = 60.0f,
            )
        assertEquals(mode1080p60.modeId, result?.modeId)
    }

    @Test
    fun `preserves current resolution and does not switch resolution`() {
        val mixedModes = listOf(mode1080p60, mode1080p24, mode4k60, mode4k24)
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = mixedModes,
                currentMode = mode4k60,
                targetFrameRate = 23.976f,
            )
        assertEquals(mode4k24.modeId, result?.modeId)
    }

    @Test
    fun `returns null when no compatible mode exists`() {
        val modes = listOf(mode1080p60)
        val result =
            DisplayRefreshRateManager.findBestDisplayMode(
                modes = modes,
                currentMode = mode1080p60,
                targetFrameRate = 23.976f,
            )
        assertNull(result)
    }

    @Test
    fun `returns null for invalid frame rates or empty modes`() {
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(allModes, mode1080p60, 0f))
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(allModes, mode1080p60, -24f))
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(allModes, mode1080p60, Float.NaN))
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(emptyList(), mode1080p60, 24f))
    }

    @Test
    fun `never falls back to another resolution when current resolution is absent`() {
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(listOf(mode4k24), mode1080p60, 24f))
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(listOf(mode1080p60, mode4k24), mode1080p60, 24f))
    }

    @Test
    fun `invalid rates modes and overflowing cadence ratios cannot be selected`() {
        for (fps in listOf(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MIN_VALUE)) {
            assertNull(DisplayRefreshRateManager.findBestDisplayMode(allModes, mode1080p60, fps))
        }
        val malformed = listOf(
            mode1080p24.copy(refreshRate = Float.POSITIVE_INFINITY),
            mode1080p24.copy(refreshRate = Float.NaN),
            mode1080p24.copy(refreshRate = -24f),
            mode1080p24.copy(modeId = 0),
        )
        assertNull(DisplayRefreshRateManager.findBestDisplayMode(malformed, mode1080p60, 24f))
        assertEquals(mode1080p24, DisplayRefreshRateManager.findBestDisplayMode(malformed + mode1080p24, mode1080p60, 24f))
    }

    @Test
    fun `equal alternatives use deterministic mode identity independent of enumeration order`() {
        val duplicate = mode1080p24.copy(modeId = 42)
        for (modes in listOf(listOf(duplicate, mode1080p24), listOf(mode1080p24, duplicate))) {
            assertEquals(mode1080p24, DisplayRefreshRateManager.findBestDisplayMode(modes, mode1080p60, 24f))
            assertEquals(duplicate, DisplayRefreshRateManager.findBestDisplayMode(modes, duplicate, 24f))
        }
    }

    @Test
    fun `conflicting valid cadence mode identities are rejected before size filtering`() {
        val sameIdDifferentRate = mode1080p24.copy(refreshRate = 48f)
        val sameIdDifferentSize = mode4k24.copy(modeId = mode1080p24.modeId)
        for (conflict in listOf(sameIdDifferentRate, sameIdDifferentSize)) {
            for (rows in listOf(listOf(mode1080p24, conflict), listOf(conflict, mode1080p24))) {
                assertNull(DisplayRefreshRateManager.findBestDisplayMode(rows, mode1080p60, 24f))
            }
        }
        assertEquals(mode1080p24, DisplayRefreshRateManager.findBestDisplayMode(
            listOf(mode1080p24, mode1080p24), mode1080p60, 24f))
    }

    @Test
    fun `invalid or conflicting current cadence identity cannot select a mode`() {
        for (current in listOf(mode1080p60.copy(modeId = 0), mode1080p60.copy(refreshRate = Float.NaN),
            mode1080p60.copy(refreshRate = 0f), mode1080p60.copy(refreshRate = 50f))) {
            assertNull(DisplayRefreshRateManager.findBestDisplayMode(allModes, current, 24f))
        }
    }
}
