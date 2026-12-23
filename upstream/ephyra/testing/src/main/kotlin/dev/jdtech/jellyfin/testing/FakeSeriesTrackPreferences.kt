package dev.jdtech.jellyfin.testing

import dev.jdtech.jellyfin.application.playback.port.SeriesTrackPreferences
import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.playback.model.SeriesTrackPreference
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

/**
 * The saved track choices of the series (#970, step 16), in memory: one row per series and track
 * type, as the database keeps them. [calls] records each read and save in order (`read <series>`,
 * `save <series> <type>`). A read waits for [readGate] when one is set, and a read or save throws
 * an [IOException] while [failReads] or [failSaves] is set.
 */
class FakeSeriesTrackPreferences : SeriesTrackPreferences {
    val rows = mutableListOf<SeriesTrackPreference>()
    val calls = mutableListOf<String>()
    var readGate: CompletableDeferred<Unit>? = null
    var failReads = false
    var failSaves = false

    override suspend fun getSeriesTrackPreferences(seriesId: ItemId): List<SeriesTrackPreference> {
        calls += "read $seriesId"
        readGate?.await()
        if (failReads) throw IOException("read failed")
        return rows.filter { it.seriesId == seriesId }
    }

    override suspend fun saveSeriesTrackPreference(preference: SeriesTrackPreference) {
        calls += "save ${preference.seriesId} ${preference.trackType}"
        if (failSaves) throw IOException("save failed")
        rows.removeAll {
            it.seriesId == preference.seriesId && it.trackType == preference.trackType
        }
        rows += preference
    }
}
