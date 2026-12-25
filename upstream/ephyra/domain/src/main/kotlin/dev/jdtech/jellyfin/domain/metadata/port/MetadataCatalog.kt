package dev.jdtech.jellyfin.domain.metadata.port

import dev.jdtech.jellyfin.domain.metadata.model.*

/** Metadata only. No stream URLs, provider admission, file paths or playback authority. */
interface MetadataCatalog {
    suspend fun search(title: String, kind: MetadataKind, year: Int? = null): List<MetadataMatch>
    suspend fun details(id: MetadataId): MetadataDetails
    suspend fun episodes(series: MetadataId, season: Int): List<MetadataEpisode>
}
