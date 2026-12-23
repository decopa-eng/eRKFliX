package dev.jdtech.jellyfin.setup.domain

import dev.jdtech.jellyfin.settings.domain.models.PermissionDefinitions
import dev.jdtech.jellyfin.testing.FakeRuntimePermissions
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * #998: [LocalNetworkAccessImpl] asks the device's permissions for the local network permission by
 * its id, and only from Android 17.
 */
class LocalNetworkAccessImplTest {
    private val id = PermissionDefinitions.localNetwork.id

    @Test
    fun `on Android 17 access is denied until the permission is granted`() {
        val permissions = FakeRuntimePermissions()
        val access = LocalNetworkAccessImpl(permissions, sdkInt = 37)

        assertTrue(access.isDenied())
        permissions.granted += id
        assertFalse(access.isDenied())
    }

    @Test
    fun `before Android 17 access is never denied`() {
        assertFalse(LocalNetworkAccessImpl(FakeRuntimePermissions(), sdkInt = 36).isDenied())
    }

    @Test
    fun `the setting's name is the system's name for the permission's group`() = runTest {
        val named = FakeRuntimePermissions(labels = mapOf(id to "Nearby devices"))
        assertEquals("Nearby devices", LocalNetworkAccessImpl(named, 37).systemSettingName())
        assertNull(LocalNetworkAccessImpl(FakeRuntimePermissions(), 37).systemSettingName())
    }
}
