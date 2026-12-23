package dev.jdtech.jellyfin.application.device.port

import kotlinx.coroutines.flow.Flow

/**
 * CE (#998): what the device says about its networks, for the code that reacts when one comes or
 * goes: the server reachability in `core` and the player's wait for the network (#450). The adapter
 * in `device` asks Android's `ConnectivityManager`.
 *
 * The flows register with the system when collected and unregister when the collector stops. When
 * the system refuses to register (too many callbacks), a flow ends without a value: the callers
 * have other signs to go on.
 */
interface NetworkSignals {
    /** Whether there is a default network at all, with or without internet. */
    fun hasNetwork(): Boolean

    /** A value each time the default network becomes available or is lost. */
    fun defaultNetworkChanges(): Flow<Unit>

    /** A value each time a network with internet access becomes available. */
    fun internetNetworkAvailable(): Flow<Unit>
}
