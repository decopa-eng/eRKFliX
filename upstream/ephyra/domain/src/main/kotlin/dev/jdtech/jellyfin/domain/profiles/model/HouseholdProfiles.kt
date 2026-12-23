package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable

/** Household identities belong to this installation, not to a media server account. */
@Serializable
data class HouseholdProfile(
    val id: String,
    val name: String,
    val avatar: String = "",
    val presentation: HouseholdPresentation = HouseholdPresentation(),
    val pin: HouseholdPin? = null,
) {
    init {
        require(id.isNotBlank())
        require(name.isNotBlank() && name.length <= 80)
        require(avatar.length <= 128)
    }
}

/** Provider and edition are explicit; identical title text is never an identity. */
@Serializable
data class HouseholdMediaKey(
    val provider: String,
    val item: String,
    val edition: String = "",
) {
    init {
        require(provider.isNotBlank() && item.isNotBlank())
    }
}

@Serializable
data class HouseholdViewingState(
    val profileId: String,
    val media: HouseholdMediaKey,
    val positionMs: Long = 0,
    val favorite: Boolean = false,
    val watched: Boolean = false,
    val displayTitle: String? = null,
    val reopenAllowed: Boolean = false,
) {
    init {
        require(profileId.isNotBlank() && positionMs >= 0)
        require(displayTitle == null || (displayTitle.isNotBlank() && displayTitle.length <= 180 && displayTitle.none { it.isISOControl() }))
    }
}

@Serializable
data class HouseholdProfiles(
    val schemaVersion: Int = 1,
    val profiles: List<HouseholdProfile> = emptyList(),
    val activeId: String? = null,
    val viewing: List<HouseholdViewingState> = emptyList(),
) {
    init {
        require(schemaVersion == 1)
        val ids = profiles.map { it.id }.toSet()
        require(ids.size == profiles.size)
        require(if (ids.isEmpty()) activeId == null else activeId in ids)
        require(viewing.all { it.profileId in ids })
        require(viewing.map { it.profileId to it.media }.toSet().size == viewing.size)
    }
}
