package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable

/** Ordered direct peer update, not an authenticated envelope. The transport must
 * establish identity and integrity before calling the receiver. No echoed local
 * revisions accepted; one fresh logical revision per message.
 */
@Serializable
data class HouseholdPeerUpdate(
    val pairingId: String,
    val sequence: Long,
    val revision: HouseholdRevision,
    val viewing: HouseholdViewingPatch? = null,
    val presentation: HouseholdPresentationPatch? = null,
) {
    init {
        require(sequence in 1 until Long.MAX_VALUE)
        require((viewing == null) != (presentation == null))
        require(listOfNotNull(viewing?.progress?.revision, viewing?.favorite?.revision,
            presentation?.presentation?.revision).all { it == revision })
    }
}

/** Immutable state intended for a single durable transaction with local profile writes.
 * Not persisted or connected to transport yet. Never trust caller-provided
 * authentication claims from network payloads.
 */
@Serializable
data class HouseholdPeerState(
    val pairingId: String,
    val localDevice: String,
    val peerDevice: String,
    val allowedKeys: Set<HouseholdSyncKey>,
    val allowedProfiles: Set<String>,
    val revoked: Boolean = false,
    val sequence: Long = 0,
    val peerCounter: Long = 0,
    val observedCounter: Long = 0,
    val viewing: List<HouseholdViewingPatch> = emptyList(),
    val presentations: List<HouseholdPresentationPatch> = emptyList(),
) {
    init {
        // Reuse canonical identity validation. A pairing ID is unique per pairing,
        // not a stable device ID. Revocation must be durably committed.
        HouseholdRevision(1, pairingId)
        HouseholdRevision(1, localDevice)
        HouseholdRevision(1, peerDevice)
        require(localDevice != peerDevice)
        require(sequence in 0 until Long.MAX_VALUE && peerCounter in 0 until Long.MAX_VALUE &&
            observedCounter in peerCounter until Long.MAX_VALUE)
        require(allowedProfiles.size <= 256 && allowedKeys.size <= 20_000)
        require(allowedKeys.all { it.profileId in allowedProfiles })
        require(allowedProfiles.all { runCatching { HouseholdRevision(1,it) }.isSuccess })
        require(viewing.size <= allowedKeys.size && presentations.size <= allowedProfiles.size)
        require(viewing.all { it.key in allowedKeys } && viewing.map { it.key }.toSet().size == viewing.size)
        require(presentations.all { it.profileId in allowedProfiles } &&
            presentations.map { it.profileId }.toSet().size == presentations.size)
        val revisions = viewing.flatMap { listOfNotNull(it.progress?.revision,it.favorite?.revision) } +
            presentations.map { it.presentation.revision }
        require(revisions.all { it.deviceId in setOf(localDevice,peerDevice) && it.counter <= observedCounter })
    }

    /** Accept exactly the next message from the independently verified peer.
     * Gaps reject: sender must retain ordered outbox until durable acknowledgement.
     * Stale/duplicate messages never mutate this state. Reconnect uses the same
     * persisted sequence; a new pairing needs a fresh ID and explicit consent.
     */
    fun receive(authenticatedPeer: String, update: HouseholdPeerUpdate): HouseholdPeerState {
        require(!revoked && authenticatedPeer == peerDevice && update.pairingId == pairingId)
        require(sequence < Long.MAX_VALUE - 1 && update.sequence == sequence + 1)
        require(update.revision.deviceId == peerDevice && update.revision.counter > peerCounter)
        val nextViewing = update.viewing?.let { patch ->
            HouseholdSyncMerge.validateViewingScope(patch, allowedKeys, setOf(localDevice, peerDevice))
            val previous = viewing.firstOrNull { it.key == patch.key }
            viewing.filterNot { it.key == patch.key } + if (previous == null) patch else HouseholdSyncMerge.viewing(previous, patch)
        } ?: viewing
        val nextPresentation = update.presentation?.let { patch ->
            require(patch.profileId in allowedProfiles)
            val previous = presentations.firstOrNull { it.profileId == patch.profileId }
            presentations.filterNot { it.profileId == patch.profileId } +
                if (previous == null) patch else HouseholdSyncMerge.presentation(previous, patch)
        } ?: presentations
        return copy(sequence = update.sequence, peerCounter = update.revision.counter,
            observedCounter = maxOf(observedCounter, update.revision.counter),
            viewing = nextViewing, presentations = nextPresentation)
    }
}
