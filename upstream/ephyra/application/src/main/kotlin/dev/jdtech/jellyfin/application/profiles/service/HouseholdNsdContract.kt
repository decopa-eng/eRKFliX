package dev.jdtech.jellyfin.application.profiles.service

/**
 * DNS-SD contract for household devices. The service label is intentionally short
 * and ASCII-compatible with DNS-SD service-name constraints.
 */
object HouseholdNsdContract {
    const val SERVICE_NAME = "eRKVISION"
    const val SERVICE_TYPE = "_erkvhouse._tcp."
    const val TXT_FRIENDLY_NAME = "fn"
    const val TXT_PROTOCOL_VERSION = "v"
    const val PROTOCOL_VERSION = "1"

    fun isPrivateIpv4(address: String): Boolean {
        val parts = address.split('.')
        if (parts.size != 4 || parts.any { !it.matches(Regex("0|[1-9][0-9]{0,2}")) }) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
    }

    /** DNS-SD endpoint must be private and directly on the selected LAN prefix. */
    fun isOnLinkIpv4(remote: String, local: String, prefix: Int): Boolean {
        if (prefix !in 1..31 || !isPrivateIpv4(remote) || !isPrivateIpv4(local) || remote == local) return false
        fun number(ip: String): Long = ip.split('.').fold(0L) { acc, octet -> (acc shl 8) or octet.toLong() }
        val hostMask = (1L shl (32 - prefix)) - 1L
        val peer = number(remote)
        if ((peer and hostMask.inv()) != (number(local) and hostMask.inv())) return false
        val host = peer and hostMask
        return prefix == 31 || (host != 0L && host != hostMask)
    }

    fun isValidPort(port: Int): Boolean = port in 1024..65535

    fun isCompatible(
        serviceName: String,
        serviceType: String,
        attributes: Map<String, ByteArray>,
    ): Boolean {
        val friendly = attributes[TXT_FRIENDLY_NAME]?.decodeToString() ?: return false
        val version = attributes[TXT_PROTOCOL_VERSION]?.decodeToString() ?: return false
        return serviceName.startsWith(SERVICE_NAME, ignoreCase = true) &&
            serviceType.trimEnd('.').equals(SERVICE_TYPE.trimEnd('.'), ignoreCase = true) &&
            friendly.equals(SERVICE_NAME, ignoreCase = true) &&
            version == PROTOCOL_VERSION
    }
}
