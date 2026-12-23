package dev.jdtech.jellyfin.domain.catalog.model

import dev.jdtech.jellyfin.domain.common.model.ItemId

/** CE (#252): stored and downloaded episode counts of one season, from the local database. */
data class SeasonEpisodeCounts(val seasonId: ItemId, val total: Int, val downloaded: Int)
