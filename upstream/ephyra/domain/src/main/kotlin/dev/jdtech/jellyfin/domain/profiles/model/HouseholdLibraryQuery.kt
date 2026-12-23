package dev.jdtech.jellyfin.domain.profiles.model

enum class HouseholdLibraryFilter { ALL, FAVORITES, IN_PROGRESS, WATCHED }

/** Locale-independent matching, including Turkish dotted/dotless I. No source lookup. */
private fun searchText(value: String): String =
    value.lowercase().replace('\u0131', 'i').replace("\u0307", "")

/** Input order is the persisted viewing order; most recently updated record first. */
fun queryHouseholdLibrary(
    viewing: List<HouseholdViewingState>,
    profileId: String,
    query: String = "",
    filter: HouseholdLibraryFilter = HouseholdLibraryFilter.ALL,
): List<HouseholdViewingState> {
    val terms = searchText(query.trim()).split(Regex("\\s+")).filter { it.isNotEmpty() }
    return viewing.asReversed().filter { record ->
        record.profileId == profileId &&
            record.media.provider == "local-document" &&
            (record.favorite || record.watched || record.positionMs > 0 || record.reopenAllowed) &&
            when (filter) {
                HouseholdLibraryFilter.ALL -> true
                HouseholdLibraryFilter.FAVORITES -> record.favorite
                HouseholdLibraryFilter.IN_PROGRESS -> !record.watched && record.positionMs > 0
                HouseholdLibraryFilter.WATCHED -> record.watched
            } &&
            (terms.isEmpty() || record.displayTitle?.let { title ->
                val normalized = searchText(title)
                terms.all { it in normalized }
            } == true)
    }
}
