package dev.jdtech.jellyfin.device

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dev.jdtech.jellyfin.application.device.port.NetworkSignals
import javax.inject.Inject
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import timber.log.Timber

/**
 * [NetworkSignals] over [ConnectivityManager] (#998). The reachability's default network callback
 * came from `core`, the player's internet callback from `player/local`.
 */
class NetworkSignalsImpl @Inject constructor(private val application: Application) :
    NetworkSignals {
    private val connectivityManager: ConnectivityManager?
        get() = application.getSystemService(ConnectivityManager::class.java)

    override fun hasNetwork(): Boolean =
        try {
            connectivityManager?.activeNetwork != null
        } catch (_: RuntimeException) {
            // A device that refuses to say: assume a network, so nothing waits for one.
            true
        }

    override fun defaultNetworkChanges(): Flow<Unit> = callbackFlow {
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(Unit)
                }

                override fun onLost(network: Network) {
                    trySend(Unit)
                }
            }
        register("the default network", callback) { it.registerDefaultNetworkCallback(callback) }
    }

    override fun internetNetworkAvailable(): Flow<Unit> = callbackFlow {
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(Unit)
                }
            }
        val request =
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
        register("networks with internet", callback) {
            it.registerNetworkCallback(request, callback)
        }
    }

    /**
     * Registers [callback] and keeps it until the collector stops. When the system refuses (too
     * many callbacks, or no permission), the flow ends without a value.
     */
    private suspend fun ProducerScope<Unit>.register(
        what: String,
        callback: ConnectivityManager.NetworkCallback,
        registration: (ConnectivityManager) -> Unit,
    ) {
        val manager = connectivityManager
        if (manager == null) {
            close()
            return
        }
        try {
            registration(manager)
            Timber.d("Watching %s", what)
        } catch (e: RuntimeException) {
            Timber.w(e, "Could not watch %s", what)
            close()
            return
        }
        awaitClose {
            try {
                manager.unregisterNetworkCallback(callback)
                Timber.d("Stopped watching %s", what)
            } catch (e: IllegalArgumentException) {
                Timber.w(e, "The callback for %s was not registered", what)
            }
        }
    }
}
