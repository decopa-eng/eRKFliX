package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable

private val syncId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

/** Logical revision, not wall time. Device identity must be bound to an authenticated peer
 * by the future transport. A clock must never reset within the same device identity.
 */
@Serializable
data class HouseholdRevision(val counter: Long, val deviceId: String) : Comparable<HouseholdRevision> {
    init {
        require(counter in 1..(Long.MAX_VALUE - 1))
        require(syncId.matches(deviceId))
    }

    override fun compareTo(other: HouseholdRevision): Int =
        counter.compareTo(other.counter).takeIf { it != 0 } ?: deviceId.compareTo(other.deviceId)

    companion object {
        fun next(deviceId: String, observed: Long): HouseholdRevision {
            require(observed in 0..(Long.MAX_VALUE - 2))
            return HouseholdRevision(observed + 1, deviceId)
        }
    }
}

@Serializable
data class HouseholdVersioned<T>(val revision: HouseholdRevision, val value: T)

@Serializable
data class HouseholdProgress(val positionMs: Long, val watched: Boolean) {
    init { require(positionMs in 0..(7L * 24 * 60 * 60 * 1000)) }
}

/** Portable logical identifiers, provisioned through explicit mapping, never URI hashes,
 * titles, account tokens, PINs, source paths, or OS permission grants.
 */
@Serializable
data class HouseholdSyncKey(val profileId: String, val mediaId: String) {
    init { require(syncId.matches(profileId) && syncId.matches(mediaId)) }
}

@Serializable
data class HouseholdViewingPatch(
    val key: HouseholdSyncKey,
    val progress: HouseholdVersioned<HouseholdProgress>? = null,
    val favorite: HouseholdVersioned<Boolean>? = null,
) {
    init { require(progress != null || favorite != null) }
}

@Serializable
data class HouseholdPresentationPatch(
    val profileId: String,
    val presentation: HouseholdVersioned<HouseholdPresentation>,
) {
    init { require(syncId.matches(profileId)) }
}

/** Pure merge contract for a directly paired, explicitly mapped two-device scope.
 * This is NOT authentication, replay protection or persistent clock storage.
 * No network or repository writes. Equal-revision unequal values are invalid.
 */
object HouseholdSyncMerge {
    private fun <T> merge(a: HouseholdVersioned<T>?, b: HouseholdVersioned<T>?): HouseholdVersioned<T>? {
        if (a == null) return b
        if (b == null) return a
        if (a.revision == b.revision) {
            require(a.value == b.value) { "Conflicting value for same revision" }
            return a
        }
        return if (a.revision > b.revision) a else b
    }

    fun viewing(a: HouseholdViewingPatch, b: HouseholdViewingPatch): HouseholdViewingPatch {
        require(a.key == b.key) { "Unmapped profile or media" }
        return HouseholdViewingPatch(a.key, merge(a.progress, b.progress), merge(a.favorite, b.favorite))
    }

    fun presentation(a: HouseholdPresentationPatch, b: HouseholdPresentationPatch): HouseholdPresentationPatch {
        require(a.profileId == b.profileId) { "Unmapped profile" }
        return HouseholdPresentationPatch(a.profileId, requireNotNull(merge(a.presentation, b.presentation)))
    }

    /** Receiver-side authorization check after authentication. Restrict the sender to
     * an explicitly approved profile/media pair and its own or this device's revisions
     * (the latter may be echoed in a merged snapshot). It is not proof of origin:
     * authenticated envelopes, local provenance, and replay/rollback checks are still required.
     */
    fun validateViewingScope(
        patch: HouseholdViewingPatch,
        allowedKeys: Set<HouseholdSyncKey>,
        allowedDevices: Set<String>,
    ) {
        require(patch.key in allowedKeys && allowedDevices.size == 2 && allowedDevices.all(syncId::matches))
        require(listOfNotNull(patch.progress?.revision, patch.favorite?.revision).all { it.deviceId in allowedDevices })
    }
}
