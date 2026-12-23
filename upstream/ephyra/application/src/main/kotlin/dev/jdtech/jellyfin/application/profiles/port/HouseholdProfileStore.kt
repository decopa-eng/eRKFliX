package dev.jdtech.jellyfin.application.profiles.port

import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles

/** One transaction for a read/modify/write; failures must preserve the previous state. */
interface HouseholdProfileStore {
    suspend fun read(): HouseholdProfiles
    suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles
}
