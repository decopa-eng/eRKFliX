package dev.jdtech.jellyfin.core.presentation.household

/** Explicit, non-persisted local playback preview choice. Null preserves existing output. */
enum class LocalAudioChoice { NIGHT, CENTRE }

/** Consume the picker intent once. Never silently apply an unknown or unavailable choice. */
internal fun localAudioChoiceForResult(requested: String?, routeAvailable: Boolean, withSubtitle: Boolean): LocalAudioChoice? {
    if (requested == null) return null
    require(routeAvailable && !withSubtitle)
    return LocalAudioChoice.entries.singleOrNull { it.name == requested }
        ?: throw IllegalArgumentException("Invalid local audio choice")
}

internal fun localPickerMayStart(videoOwner: String?, subtitleOwner: String?, checkingAudioResult: Boolean): Boolean =
    videoOwner == null && subtitleOwner == null && !checkingAudioResult

internal fun localAudioResultAllowed(
    requestedProfile: String,
    activeProfile: String?,
    accessible: Boolean,
    localRouteCurrent: Boolean,
): Boolean = requestedProfile == activeProfile && accessible && localRouteCurrent
