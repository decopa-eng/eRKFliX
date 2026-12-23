package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertEquals
import org.junit.Test

class HouseholdViewingListTest {
    @Test
    fun positionsAreFormattedWithoutLocaleDependentDigits() {
        assertEquals("00:00", positionLabel(0))
        assertEquals("01:05", positionLabel(65_000))
        assertEquals("2:01:05", positionLabel(7_265_000))
        assertEquals("00:00", positionLabel(-1))
    }
}
