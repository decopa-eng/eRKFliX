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
