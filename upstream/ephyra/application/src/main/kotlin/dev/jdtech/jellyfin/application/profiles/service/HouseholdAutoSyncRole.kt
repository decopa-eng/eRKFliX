package dev.jdtech.jellyfin.application.profiles.service

/**
 * Deterministic dialer election for foreground automatic discovery.
 *
 * Discovery is not authentication: callers must still perform the existing
 * mutual nonce/HMAC handshake. The lower canonical device UUID initiates;
 * the higher UUID accepts. This prevents two simultaneously resumed peers
 * from both opening client sessions with incompatible transcript roles.
 */
internal object HouseholdAutoSyncRole {
    enum class Role { INITIATOR, ACCEPTOR }

    fun forPeers(localDeviceId: String, peerDeviceId: String): Role {
        require(isCanonicalUuid(localDeviceId)) { "Invalid local device identity" }
        require(isCanonicalUuid(peerDeviceId)) { "Invalid peer device identity" }
        require(!localDeviceId.equals(peerDeviceId, ignoreCase = true)) {
            "A device cannot synchronize with itself"
        }
        return if (localDeviceId.lowercase() < peerDeviceId.lowercase()) {
            Role.INITIATOR
        } else {
            Role.ACCEPTOR
        }
    }

    private fun isCanonicalUuid(value: String): Boolean =
        value.matches(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
}
