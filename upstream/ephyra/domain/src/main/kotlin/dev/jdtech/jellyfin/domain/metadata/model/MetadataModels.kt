package dev.jdtech.jellyfin.domain.metadata.model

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
