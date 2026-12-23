package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.application.device.port.NetworkSignals
import dev.jdtech.jellyfin.application.device.port.RuntimePermissions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * [NetworkSignals] a test sets by hand (#998). [changeDefaultNetwork] and [internetComesBack] reach
 * the collectors at that moment; nothing is kept for a collector that comes later.
 */
class FakeNetworkSignals(var network: Boolean = true) : NetworkSignals {
    private val defaultChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    private val internet = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    /** How many collect the default network's changes now. */
    val defaultNetworkWatchers: Int
        get() = defaultChanges.subscriptionCount.value

    override fun hasNetwork(): Boolean = network

    override fun defaultNetworkChanges(): Flow<Unit> = defaultChanges

    override fun internetNetworkAvailable(): Flow<Unit> = internet

    fun changeDefaultNetwork() {
        defaultChanges.tryEmit(Unit)
    }

    fun internetComesBack() {
        internet.tryEmit(Unit)
    }
}

/** [RuntimePermissions] a test sets by hand (#998): [granted] ids, and a group label per id. */
class FakeRuntimePermissions(
    val granted: MutableSet<String> = mutableSetOf(),
    private val labels: Map<String, String> = emptyMap(),
) : RuntimePermissions {
    override fun isGranted(permissionId: String): Boolean = permissionId in granted

    override suspend fun systemGroupLabel(permissionId: String): String? = labels[permissionId]
}
