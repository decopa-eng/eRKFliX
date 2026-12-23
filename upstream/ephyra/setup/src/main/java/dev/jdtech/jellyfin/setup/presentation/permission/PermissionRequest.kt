package dev.jdtech.jellyfin.setup.presentation.permission

import dev.jdtech.jellyfin.settings.domain.models.Permission
import kotlinx.coroutines.flow.Flow

/** A runtime permission the app asks the user to grant. */
data class PermissionRequest(val permission: Permission, val decision: PermissionDecision)

/**
 * #969: whether the user has decided on a permission, by granting it or skipping it, kept across
 * starts. The setup's Hilt module keeps it in the preferences.
 */
interface PermissionDecision {
    val decided: Boolean

    /** [decided] when collected, then every change, also from outside the permission screen. */
    fun observe(): Flow<Boolean>

    /** Marks the permission as decided. */
    fun decide()
}
