package dev.jdtech.jellyfin.application.device.port

/**
 * CE (#998): the state of the app's runtime permissions, by the system's id
 * (`android.permission.…`). The adapter in `device` asks the system; the setup's permission screen
 * and the local network check (#376) read it here.
 */
interface RuntimePermissions {
    /** Whether [permissionId] is granted. A permission the system does not know is not granted. */
    fun isGranted(permissionId: String): Boolean

    /**
     * The name of the group the system settings list [permissionId] under ("Nearby devices"), in
     * the system's language, or null when the system does not tell.
     */
    suspend fun systemGroupLabel(permissionId: String): String?
}
