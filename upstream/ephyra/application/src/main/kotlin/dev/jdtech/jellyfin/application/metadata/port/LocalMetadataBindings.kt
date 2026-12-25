package dev.jdtech.jellyfin.application.metadata.port

import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey

/** Separate device-local metadata association. Does not grant file access,
 * change viewing history, enroll a profile, or authorize remote playback.
 * The caller must verify current profile and explicit selection before write.
 */
data class LocalMetadataScope(val profileId: String, val media: HouseholdMediaKey) {
    init {
        require(profileId.length in 1..128 && profileId.none { it.isISOControl() })
        require(media.provider == "local-document")
        require(Regex("[0-9a-f]{64}").matches(media.item))
        require(media.edition.length <= 128 && media.edition.none { it.isISOControl() })
    }
}

interface LocalMetadataBindings {
    suspend fun find(scope: LocalMetadataScope): MetadataId?
    /** Compare against the previously displayed binding. Reject stale choices. */
    suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?)
    suspend fun removeProfile(profileId: String)
    suspend fun removeProfiles(profileIds: Set<String>) { profileIds.forEach { removeProfile(it) } }
}

/** Explicit device-local maintenance, separate from profile/media authority.
 * Only a demonstrably malformed supported-format file may be reset.
 * Healthy, absent, unsupported-version and inaccessible files are preserved.
 */
interface LocalMetadataBindingRecovery {
    enum class Status { HEALTHY, CORRUPT }
    suspend fun status(): Status
    /** Recheck corruption under the store lock immediately before replacement. */
    suspend fun resetCorrupt(): Boolean
}
