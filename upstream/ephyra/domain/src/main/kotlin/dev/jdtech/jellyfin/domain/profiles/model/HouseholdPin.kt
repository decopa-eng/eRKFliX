package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.Serializable

/** Local household convenience lock; not encryption or an OS security boundary. */
@Serializable
data class HouseholdPin(val salt: String, val hash: String) {
    init {
        require(salt.matches(Regex("[A-Za-z0-9+/]{22}==")))
        require(hash.matches(Regex("[A-Za-z0-9+/]{43}=")))
    }

    override fun toString(): String = "HouseholdPin(redacted)"
}
