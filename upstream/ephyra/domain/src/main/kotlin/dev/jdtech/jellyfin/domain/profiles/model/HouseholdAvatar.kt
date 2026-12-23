package dev.jdtech.jellyfin.domain.profiles.model

/** Stable persisted identifiers, independent of theme and translated labels. */
enum class HouseholdAvatar(val key: String) {
    DEFAULT(""), GOLD("gold"), SILVER("silver"), JADE("jade"), SAPPHIRE("sapphire"), RUBY("ruby");

    companion object {
        fun fromKey(key: String): HouseholdAvatar = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
