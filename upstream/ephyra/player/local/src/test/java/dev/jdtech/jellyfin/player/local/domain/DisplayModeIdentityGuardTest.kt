package dev.jdtech.jellyfin.player.local.domain

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class DisplayModeIdentityGuardTest {
    @Test fun `initial unattached display does not prevent first valid attachment`() {
        val guard = DisplayModeIdentityGuard()
        assertFalse(guard.admit(null))
        assertFalse(guard.admit(-1))
        assertTrue(guard.admit(0))
        assertTrue(guard.admit(0))
    }

    @Test fun `different display invalidates attachment even when mode id is reused`() {
        val guard = DisplayModeIdentityGuard()
        val lease = DisplayModePreferenceLease()
        var preference = 0
        val writes = mutableListOf<Int>()
        fun write(value: Int) { preference = value; writes.add(value) }
        fun update(display: Int, target: Int) {
            if (guard.admit(display)) lease.reconcile(preference,target,1,::write)
            else lease.restore(preference,::write)
        }
        update(0,6)
        update(2,6)
        update(2,7)
        update(0,8)
        assertEquals(listOf(6,0),writes)
    }

    @Test fun `display disappearance requires a new attachment before requesting again`() {
        val guard = DisplayModeIdentityGuard()
        assertTrue(guard.admit(2))
        assertFalse(guard.admit(null))
        assertFalse(guard.admit(2))
        assertFalse(guard.admit(3))
        assertTrue(DisplayModeIdentityGuard().admit(3))
    }

    @Test fun `display handoff preserves foreign explicit preference`() {
        val guard = DisplayModeIdentityGuard()
        val lease = DisplayModePreferenceLease()
        var preference = 0
        val writes = mutableListOf<Int>()
        fun write(value: Int) { preference = value; writes.add(value) }
        assertTrue(guard.admit(0))
        lease.reconcile(preference,6,1,::write)
        preference = 42
        assertFalse(guard.admit(4))
        lease.restore(preference,::write)
        assertEquals(42,preference)
        assertEquals(listOf(6),writes)
    }
}
