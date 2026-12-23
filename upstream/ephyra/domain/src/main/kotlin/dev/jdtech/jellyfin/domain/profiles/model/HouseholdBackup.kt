package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.json.Json

/** Portable local metadata only. Never transfers OS document grants or server accounts. */
object HouseholdBackup {
    const val MAX_BYTES = 4 * 1024 * 1024
    private val localKey = Regex("[0-9a-f]{64}")

    fun portable(state: HouseholdProfiles): HouseholdProfiles {
        val result = state.copy(viewing = state.viewing.filter { it.media.provider == "local-document" }
            .map { it.copy(reopenAllowed = false) })
        validate(result)
        return result
    }

    fun encode(state: HouseholdProfiles): ByteArray =
        Json.encodeToString(HouseholdProfiles.serializer(), portable(state))
            .encodeToByteArray().also { require(it.size <= MAX_BYTES) }

    fun decode(bytes: ByteArray): HouseholdProfiles {
        require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES)
        val state = Json.decodeFromString(HouseholdProfiles.serializer(), bytes.decodeToString(throwOnInvalidSequence = true))
        validate(state)
        return state
    }

    private fun validate(state: HouseholdProfiles) {
        require(state.profiles.none { it.pin != null }) { "Plaintext backups cannot contain protected profiles" }
        require(state.profiles.size <= 256 && state.viewing.size <= 20_000)
        require(state.profiles.all { it.id.length <= 128 && it.id.none { c -> c.isISOControl() || c == '/' || c == '\\' || c == ':' } })
        require(state.viewing.all {
            it.media.provider == "local-document" && localKey.matches(it.media.item) &&
                it.media.edition.isEmpty() && !it.reopenAllowed &&
                it.displayTitle?.let { title -> !title.contains('/') && !title.contains('\\') && !title.contains("://") } != false
        })
    }
}
