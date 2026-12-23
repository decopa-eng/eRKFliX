package dev.jdtech.jellyfin.device

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import dev.jdtech.jellyfin.application.device.port.RuntimePermissions
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [RuntimePermissions] over the package manager (#998). It was `isPermissionGranted` in `core` and
 * `systemPermissionGroupLabel` in `setup`.
 */
class RuntimePermissionsImpl @Inject constructor(private val application: Application) :
    RuntimePermissions {

    override fun isGranted(permissionId: String): Boolean =
        application.checkSelfPermission(permissionId) == PackageManager.PERMISSION_GRANTED

    /**
     * The platform keeps the mapping from a permission to its group in the permission controller
     * and answers through a callback, so this never blocks. It gives up after two seconds.
     */
    override suspend fun systemGroupLabel(permissionId: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val packageManager = application.packageManager
        return try {
            val group =
                withTimeoutOrNull(2_000) {
                    suspendCancellableCoroutine<String?> { continuation ->
                        packageManager.getGroupOfPlatformPermission(
                            permissionId,
                            application.mainExecutor,
                        ) { group ->
                            if (continuation.isActive) continuation.resume(group)
                        }
                    }
                } ?: return null
            packageManager
                .getPermissionGroupInfo(group, 0)
                .loadLabel(packageManager)
                .toString()
                .takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }
}
