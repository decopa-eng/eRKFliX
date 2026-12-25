package dev.jdtech.jellyfin.application.metadata.service

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.metadata.model.*
import dev.jdtech.jellyfin.domain.metadata.port.MetadataCatalog
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import kotlinx.coroutines.*
import kotlin.test.*

class LocalMetadataServiceTest {
    private class Store : HouseholdProfileStore {
        var state = HouseholdProfiles()
        override suspend fun read() = state
        override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles {
            state = transform(state)
            return state
        }
    }
    private class Bindings : LocalMetadataBindings {
        val entries = mutableMapOf<LocalMetadataScope, MetadataId>()
        override suspend fun find(scope: LocalMetadataScope) = entries[scope]
        override suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?) {
            check(entries[scope] == expected)
            if (chosen == null) entries.remove(scope) else entries[scope] = chosen
        }
        override suspend fun removeProfile(profileId: String) { entries.keys.removeAll { it.profileId == profileId } }
    }
    private class Fixture {
        var next = 0
        val profiles = HouseholdProfileService(Store(), newId = { (++next).toString() })
        val media = HouseholdMediaKey("local-document", "a".repeat(64))
        val scope = LocalMetadataScope("1", media)
        val bindings = Bindings()
        val movie = MetadataMatch(MetadataId(MetadataKind.MOVIE, 42), "Film", null, 2020, null)
        val other = MetadataMatch(MetadataId(MetadataKind.MOVIE, 43), "Other", null, 2020, null)
        val series = MetadataMatch(MetadataId(MetadataKind.TV, 44), "Series", null, 2020, null)
        var episodeRequests = 0
        var episodeResponse: suspend () -> List<MetadataEpisode> = {
            listOf(MetadataEpisode(2, "Second", null, null), MetadataEpisode(1, "First", null, null),
                MetadataEpisode(1, "Duplicate", null, null), MetadataEpisode(0, "Invalid", null, null))
        }
        var requests = 0
        var response: suspend () -> List<MetadataMatch> = { listOf(movie, other) }
        val catalog = object : MetadataCatalog {
            override suspend fun search(title: String, kind: MetadataKind, year: Int?): List<MetadataMatch> {
                requests++
                return response()
            }
            override suspend fun details(id: MetadataId): MetadataDetails {
                requests++
                val match = if (id == series.id) series else movie
                return MetadataDetails(match, "Description", null, 7.0, emptyList(), emptyList(), emptyList(),
                    listOf(other), if (id == series.id) listOf(MetadataSeason(0, "Specials", null), MetadataSeason(1, "Season 1", null)) else emptyList())
            }
            override suspend fun episodes(series: MetadataId, season: Int): List<MetadataEpisode> {
                check(series == this@Fixture.series.id && season in 0..1)
                episodeRequests++
                return episodeResponse()
            }
        }
        val service = LocalMetadataService(profiles, bindings, catalog)
        suspend fun init() {
            profiles.create("One")
            profiles.create("Two")
            profiles.recordPlayback("1", media, 123, false)
            profiles.recordPlayback("2", media, 456, false)
        }
        suspend fun search(selection: LocalMetadataService.Selection) =
            service.search(selection, "Film", MetadataKind.MOVIE, 2020)
    }

    private suspend fun Fixture.seriesPreview(): LocalMetadataService.Preview {
        response = { listOf(series) }
        val selection = service.open(scope)
        val results = service.search(selection, "Series", MetadataKind.TV, null)
        return service.preview(selection, results, series.id)
    }

    @Test fun admittedSeasonEpisodesAreOrderedAndDeduplicated(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val preview = f.seriesPreview()
        val rows = f.service.episodes(preview, 1)
        assertEquals(listOf(1, 2), rows.map { it.number })
        assertEquals(1, f.episodeRequests)
        assertNull(f.bindings.find(f.scope))
    }

    @Test fun unknownSeasonAndMovieCannotTriggerEpisodeRequest(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val preview = f.seriesPreview()
        assertFailsWith<IllegalArgumentException> { f.service.episodes(preview, 99) }
        f.response = { listOf(f.movie) }
        val selection = f.service.open(f.scope)
        val results = f.search(selection)
        val moviePreview = f.service.preview(selection, results, f.movie.id)
        assertFailsWith<IllegalArgumentException> { f.service.episodes(moviePreview, 0) }
        assertFailsWith<IllegalArgumentException> { f.service.confirm(results, f.other.id) }
        assertEquals(0, f.episodeRequests)
        assertNull(f.bindings.find(f.scope))
    }

    @Test fun oldPreviewCannotQueryAfterConsentRotation(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val preview = f.seriesPreview()
        f.service.disable(); f.service.enable()
        assertFailsWith<IllegalStateException> { f.service.episodes(preview, 0) }
        assertEquals(0, f.episodeRequests)
    }

    @Test fun profileSwitchDuringEpisodesRejectsReturnedRows(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val preview = f.seriesPreview()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        f.episodeResponse = { started.complete(Unit); release.await(); listOf(MetadataEpisode(1, "First", null, null)) }
        supervisorScope {
            val task = async(start = CoroutineStart.UNDISPATCHED) { f.service.episodes(preview, 1) }
            try {
                withTimeout(5000) { started.await() }
                f.profiles.select("2")
            } finally { release.complete(Unit) }
            assertFailsWith<IllegalArgumentException> { task.await() }
        }
        assertNull(f.bindings.find(f.scope))
    }

    @Test fun disabledUnknownAndInactiveRecordsDoNotQuery() = runBlocking {
        val f = Fixture(); f.init()
        assertFailsWith<IllegalStateException> { f.service.open(f.scope) }
        f.service.enable()
        assertFailsWith<IllegalArgumentException> { f.service.open(f.scope.copy(profileId = "2")) }
        assertFailsWith<IllegalArgumentException> { f.service.open(f.scope.copy(media = f.media.copy(item = "b".repeat(64)))) }
        val selection = f.service.open(f.scope)
        assertFailsWith<IllegalArgumentException> { f.service.search(selection, "/private/movie.mp4", MetadataKind.MOVIE, null) }
        assertEquals(0, f.requests)
    }

    @Test fun explicitResultChoiceAndUnbindPreserveHousehold() = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val before = f.profiles.snapshot()
        val selection = f.service.open(f.scope)
        val results = f.search(selection)
        assertNull(f.bindings.find(f.scope))
        assertEquals(2, results.matches.size)
        assertFailsWith<IllegalArgumentException> { f.service.confirm(results, MetadataId(MetadataKind.MOVIE, 99)) }
        assertEquals(f.movie.id, f.service.details(selection, results, f.movie.id).match.id)
        f.service.confirm(results, f.movie.id)
        assertEquals(f.movie.id, f.bindings.find(f.scope))
        f.service.unbind(f.service.open(f.scope))
        assertNull(f.bindings.find(f.scope))
        assertEquals(before, f.profiles.snapshot())
    }

    @Test fun profileSwitchAwayAndBackInvalidatesOldChoices() = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val results = f.search(f.service.open(f.scope))
        f.profiles.select("2"); f.profiles.select("1")
        assertFailsWith<IllegalStateException> { f.service.confirm(results, f.movie.id) }
        assertNull(f.bindings.find(f.scope))
    }

    @Test fun revokeAndReenableInvalidatesInFlightSearch() = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        f.response = { started.complete(Unit); release.await(); listOf(f.movie) }
        supervisorScope {
            val selection = f.service.open(f.scope)
            val task = async(start = CoroutineStart.UNDISPATCHED) { f.search(selection) }
            try {
                withTimeout(5000) { started.await() }
                f.service.disable(); f.service.enable()
            } finally { release.complete(Unit) }
            assertFailsWith<IllegalStateException> { task.await() }
        }
        assertNull(f.bindings.find(f.scope))
    }

    @Test fun staleCompareAndReplaceAndPinLockRejectCommit() = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val selection = f.service.open(f.scope)
        val first = f.search(selection)
        val second = f.search(selection)
        f.service.confirm(first, f.movie.id)
        assertFailsWith<IllegalStateException> { f.service.confirm(second, f.other.id) }
        f.profiles.changePin("1", null, "1234")
        val next = f.search(f.service.open(f.scope))
        f.profiles.lockActive()
        assertFailsWith<IllegalArgumentException> { f.service.confirm(next, f.other.id) }
        f.profiles.unlockAndSelect("1", "1234")
        assertFailsWith<IllegalStateException> { f.service.confirm(next, f.other.id) }
        assertEquals(f.movie.id, f.bindings.find(f.scope))
    }

    @Test fun profileSwitchDuringSearchDiscardsReturnedResults() = runBlocking {
        val f = Fixture(); f.init(); f.service.enable()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        f.response = { started.complete(Unit); release.await(); listOf(f.movie) }
        supervisorScope {
            val selection = f.service.open(f.scope)
            val task = async(start = CoroutineStart.UNDISPATCHED) { f.search(selection) }
            try {
                withTimeout(5000) { started.await() }
                f.profiles.select("2")
            } finally { release.complete(Unit) }
            assertFailsWith<IllegalArgumentException> { task.await() }
        }
        assertNull(f.bindings.find(f.scope))
    }
}
