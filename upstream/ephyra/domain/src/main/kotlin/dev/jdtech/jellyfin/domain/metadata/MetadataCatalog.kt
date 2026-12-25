package dev.jdtech.jellyfin.domain.metadata

import java.text.Normalizer
import java.util.Locale

enum class MetadataKind { MOVIE, TV }
data class MetadataId(val kind: MetadataKind, val id: Int) {
    init { require(id > 0) }
}
data class MetadataMatch(
    val id: MetadataId,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val poster: String?,
)
data class MetadataDetails(
    val match: MetadataMatch,
    val overview: String?,
    val backdrop: String?,
    val rating: Double?,
    val genres: List<String>,
    val cast: List<String>,
    val directors: List<String>,
    val recommendations: List<MetadataMatch>,
    val seasons: List<MetadataSeason>,
)
data class MetadataSeason(val number: Int, val title: String, val poster: String?)
data class MetadataEpisode(val number: Int, val title: String, val overview: String?, val still: String?)

/** Metadata only. No stream URLs, provider admission, file paths or playback authority. */
interface MetadataCatalog {
    suspend fun search(title: String, kind: MetadataKind, year: Int? = null): List<MetadataMatch>
    suspend fun details(id: MetadataId): MetadataDetails
    suspend fun episodes(series: MetadataId, season: Int): List<MetadataEpisode>
}

/** A suggestion, never permission to silently change a local media identity.
 * Exact normalized title and explicit year must identify one result only. */
fun uniqueMetadataSuggestion(title: String, year: Int?, results: List<MetadataMatch>): MetadataMatch? {
    if (year == null || title.isBlank()) return null
    fun normalized(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .trim().replace(Regex("\\s+"), " ")
    val query = normalized(title)
    return results.filter { it.year == year &&
        (normalized(it.title) == query || it.originalTitle?.let(::normalized) == query)
    }.distinctBy { it.id }.singleOrNull()
}
