package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdAvatar
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdBackup
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfile
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdPresentation
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdViewingState
import kotlin.uuid.Uuid

class HouseholdProfileService(
    private val store: HouseholdProfileStore,
    private val newId: () -> String = { Uuid.random().toString() },
) {
    suspend fun snapshot(): HouseholdProfiles = store.read()

    suspend fun exportBackup(): ByteArray = HouseholdBackup.encode(store.read())

    /** Never overwrite an existing household or trust permissions in an imported backup. */
    suspend fun restoreEmptyHousehold(bytes: ByteArray): HouseholdProfiles {
        val imported = HouseholdBackup.decode(bytes)
        return store.update { current ->
            require(current.profiles.isEmpty() && current.viewing.isEmpty()) { "Household is not empty" }
            imported
        }
    }

    suspend fun create(name: String, avatar: String = ""): HouseholdProfiles =
        store.update { state ->
            val profile = HouseholdProfile(newId(), name.trim(), avatar)
            state.copy(profiles = state.profiles + profile, activeId = state.activeId ?: profile.id)
        }

    suspend fun select(profileId: String): HouseholdProfiles =
        store.update { state ->
            require(state.profiles.any { it.id == profileId })
            state.copy(activeId = profileId)
        }

    suspend fun rename(profileId: String, name: String): HouseholdProfiles =
        store.update { state ->
            require(state.profiles.any { it.id == profileId })
            state.copy(profiles = state.profiles.map { if (it.id == profileId) it.copy(name = name.trim()) else it })
        }

    suspend fun setAvatar(profileId: String, avatar: HouseholdAvatar): HouseholdProfiles =
        store.update { state ->
            require(state.profiles.any { it.id == profileId })
            state.copy(profiles = state.profiles.map {
                if (it.id == profileId) it.copy(avatar = avatar.key) else it
            })
        }

    suspend fun setPresentation(profileId: String, presentation: HouseholdPresentation): HouseholdProfiles =
        store.update { state ->
            require(state.profiles.any { it.id == profileId })
            state.copy(profiles = state.profiles.map {
                if (it.id == profileId) it.copy(presentation = presentation) else it
            })
        }

    /** Call only after explicit profile deletion confirmation in the eventual UI. */
    suspend fun delete(profileId: String): HouseholdProfiles =
        store.update { state ->
            require(state.profiles.any { it.id == profileId })
            val remaining = state.profiles.filterNot { it.id == profileId }
            state.copy(
                profiles = remaining,
                activeId = if (state.activeId == profileId) remaining.firstOrNull()?.id else state.activeId,
                viewing = state.viewing.filterNot { it.profileId == profileId },
            )
        }

    /** Capture profileId at playback start, never infer it from the currently selected profile. */
    suspend fun recordPlayback(
        profileId: String,
        media: HouseholdMediaKey,
        positionMs: Long,
        watched: Boolean,
        displayTitle: String? = null,
    ) = changeViewing(profileId, media) {
        it.copy(positionMs = positionMs, watched = watched, displayTitle = cleanDisplayTitle(displayTitle) ?: it.displayTitle)
    }

    suspend fun setFavorite(
        profileId: String,
        media: HouseholdMediaKey,
        favorite: Boolean,
        displayTitle: String? = null,
    ) = changeViewing(profileId, media) {
        it.copy(favorite = favorite, displayTitle = cleanDisplayTitle(displayTitle) ?: it.displayTitle)
    }

    suspend fun setReopenAllowed(profileId: String, media: HouseholdMediaKey, allowed: Boolean): HouseholdProfiles =
        store.update { state ->
            require(media.provider == "local-document")
            require(state.viewing.any { it.profileId == profileId && it.media == media })
            state.copy(viewing = state.viewing.map {
                if (it.profileId == profileId && it.media == media) it.copy(reopenAllowed = allowed) else it
            })
        }

    private fun cleanDisplayTitle(value: String?): String? {
        val title = value?.filterNot { it.isISOControl() }?.trim()?.take(180)?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null
        // The title is a display name, never a source URL or filesystem path.
        return title.takeUnless { it.contains("://") || it.contains('/') || it.contains('\\') }
    }

    private suspend fun changeViewing(
        profileId: String,
        media: HouseholdMediaKey,
        transform: (HouseholdViewingState) -> HouseholdViewingState,
    ): HouseholdProfiles = store.update { state ->
        require(state.profiles.any { it.id == profileId })
        val previous = state.viewing.firstOrNull { it.profileId == profileId && it.media == media }
            ?: HouseholdViewingState(profileId, media)
        val next = transform(previous)
        state.copy(viewing = state.viewing.filterNot { it.profileId == profileId && it.media == media } + next)
    }
}
