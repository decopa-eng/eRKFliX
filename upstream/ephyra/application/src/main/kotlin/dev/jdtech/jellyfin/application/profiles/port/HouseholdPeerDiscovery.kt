package dev.jdtech.jellyfin.application.profiles.port

import java.net.Socket

/**
 * Foreground-only DNS-SD discovery for an already paired household peer.
 * Peer handles are process-local; implementations must not persist host addresses.
 * Discovery is not authentication: callers must still execute the paired HMAC protocol.
 */
interface HouseholdPeerDiscovery {
    data class Peer(
        val handle: String,
        val displayName: String,
        val address: String,
        val port: Int,
    )

    /** Installation-local opt-in; defaults to false and contains no peer address or key. */
    val automaticEnabled: kotlinx.coroutines.flow.StateFlow<Boolean>
    fun setAutomaticEnabled(enabled: Boolean)
    fun hasLocalNetworkPermission(): Boolean
    /** Current private IPv4 of the active household Wi-Fi/Ethernet network. */
    fun localIpv4(): String
    /** Register only after the matching foreground listener has bound successfully. */
    suspend fun advertise(port: Int, expectedLocalIpv4: String)
    /** API 37+ displays the system picker; older Android uses DNS-SD browse/resolve. */
    suspend fun discover(): Peer?
    /** Never displays a picker; Android 37+ only uses previously approved services. */
    suspend fun discoverApproved(): Peer?
    /** Opens a socket on the exact Network attached to the picker-approved service. */
    suspend fun openSocket(peer: Peer): Socket
    /** Suspend until the current LAN or service permission becomes invalid. */
    suspend fun awaitNetworkInvalidation() { kotlinx.coroutines.awaitCancellation() }
    fun stopAdvertising()
    fun stopDiscovery()
}
