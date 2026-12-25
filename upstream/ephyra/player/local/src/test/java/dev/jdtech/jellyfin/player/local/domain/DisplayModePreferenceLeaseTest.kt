package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class DisplayModePreferenceLeaseTest {
    private class Fixture(initial: Int = 0) {
        val lease = DisplayModePreferenceLease()
        var preference = initial
        val writes = mutableListOf<Int>()
        fun update(target: Int?, current: Int = 1) =
            lease.reconcile(preference, target, current, ::write)
        fun restore() = lease.restore(preference, ::write)
        private fun write(value: Int) {
            writes += value
            preference = value
        }
    }

    @Test fun `only owned preference is restored once`() {
        val f = Fixture()
        f.update(6)
        f.update(6, 6)
        f.restore()
        f.restore()
        assertEquals(listOf(6, 0), f.writes)
    }

    @Test fun `explicit external preference is never overridden or reset`() {
        val f = Fixture(42)
        f.update(6)
        f.restore()
        assertEquals(42, f.preference)
        assertEquals(emptyList(), f.writes)
    }

    @Test fun `external takeover relinquishes attachment`() {
        val f = Fixture()
        f.update(6)
        f.preference = 42
        f.update(7)
        f.restore()
        f.preference = 0
        f.update(7)
        assertEquals(listOf(6), f.writes)
    }

    @Test fun `reset after external takeover preserves foreign preference`() {
        val f = Fixture()
        f.update(6)
        f.preference = 42
        f.restore()
        f.update(7)
        assertEquals(42, f.preference)
        assertEquals(listOf(6), f.writes)
    }

    @Test fun `unknown new item releases previous mode and next valid item can claim`() {
        val f = Fixture()
        f.update(6)
        f.update(null)
        f.update(7)
        assertEquals(listOf(6, 0, 7), f.writes)
    }

    @Test fun `current mode needs no claim but stale pending request is replaced`() {
        val f = Fixture()
        f.update(1)
        f.update(6)
        f.update(1)
        f.restore()
        assertEquals(listOf(6, 1, 0), f.writes)
    }

    @Test fun `replacement window leases remain separate`() {
        val old = Fixture()
        val replacement = Fixture(42)
        old.update(6)
        old.restore()
        replacement.update(7)
        assertEquals(listOf(6, 0), old.writes)
        assertEquals(42, replacement.preference)
        assertEquals(emptyList(), replacement.writes)
    }

    @Test fun `only unambiguous finite selected rates are admitted`() {
        assertEquals(24f, unambiguousSelectedFrameRate(listOf(24f, 24f)))
        for (rates in listOf(emptyList(), listOf(24f, 25f), listOf(24f, -1f),
                listOf(Float.NaN), listOf(Float.POSITIVE_INFINITY), listOf(0f))) {
            assertNull(unambiguousSelectedFrameRate(rates))
        }
    }
}
