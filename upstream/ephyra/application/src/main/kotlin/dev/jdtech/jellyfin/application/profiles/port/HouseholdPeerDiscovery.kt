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

    fun hasLocalNetworkPermission(): Boolean
    /** Current private IPv4 of the active household Wi-Fi/Ethernet network. */
    fun localIpv4(): String
    /** Register only after the matching foreground listener has bound successfully. */
    suspend fun advertise(port: Int, expectedLocalIpv4: String)
    /** API 37+ displays the system picker; older Android uses DNS-SD browse/resolve. */
    suspend fun discover(): Peer?
    /** Opens a socket on the exact Network attached to the picker-approved service. */
    suspend fun openSocket(peer: Peer): Socket
    fun stopAdvertising()
    fun stopDiscovery()
}
