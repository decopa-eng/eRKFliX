package dev.jdtech.jellyfin.application.metadata.service

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindingRecovery
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.metadata.model.MetadataDetails
import dev.jdtech.jellyfin.domain.metadata.model.MetadataEpisode
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.metadata.model.MetadataMatch
import dev.jdtech.jellyfin.domain.metadata.port.MetadataCatalog
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared phone/TV use cases. Network reads never hold the profile or consent lock.
 * The composition root must call enable only after explicit opt-in/credential
 * provisioning and disable before revocation. The UI must cancel hidden dialogs,
 * discard stale results and display a confirmation before calling confirm.
 * No playback access or household record is changed by metadata association.
 */
class LocalMetadataService(
    private val profiles: HouseholdProfileService,
    private val bindings: LocalMetadataBindings,
    private val catalog: MetadataCatalog,
) {
    private val gate = Mutex()
    private var optIn: Any? = null

    suspend fun enable(): Unit = gate.withLock {
        if (optIn == null) optIn = Any()
    }
    suspend fun disable(): Unit = gate.withLock { optIn = null }

    class Selection internal constructor(
        internal val owner: LocalMetadataService,
        val scope: LocalMetadataScope,
        val current: MetadataId?,
        internal val consent: Any,
        internal val profileSession: Any,
    )
    class Results internal constructor(
        internal val selection: Selection,
        internal val admitted: Set<MetadataId>,
        val matches: List<MetadataMatch>,
    )

    /** Read-only capability issued only after a verified detail response.
     * Season authority is captured separately from display data. It never
     * grants permission to bind a recommendation or start playback.
     */
    class Preview internal constructor(
        internal val selection: Selection,
        val details: MetadataDetails,
        internal val admittedSeasons: Set<Int>,
    )

    suspend fun open(scope: LocalMetadataScope): Selection = gate.withLock {
        val consent = checkNotNull(optIn) { "Metadata disabled" }
        profiles.withActiveLocalMetadataRecord(scope.profileId, scope.media) { session ->
            Selection(this, scope, bindings.find(scope), consent, session)
        }
    }

    private suspend fun <T> guarded(selection: Selection, action: suspend () -> T): T =
        gate.withLock {
            check(selection.owner === this && optIn === selection.consent) { "Stale metadata session" }
            profiles.withActiveLocalMetadataRecord(
                selection.scope.profileId, selection.scope.media, selection.profileSession,
            ) { action() }
        }

    suspend fun verify(selection: Selection) = guarded(selection) { Unit }

    internal suspend fun recoveryStatus(profileId: String?, recovery: LocalMetadataBindingRecovery) =
        gate.withLock { profiles.withMetadataMaintenance(profileId) { recovery.status() } }

    internal suspend fun resetCorruptBindings(profileId: String?, recovery: LocalMetadataBindingRecovery): Boolean =
        gate.withLock {
            check(optIn == null) { "Disable metadata before recovery" }
            profiles.withMetadataMaintenance(profileId) { recovery.resetCorrupt() }
        }

    suspend fun search(selection: Selection, title: String, kind: MetadataKind, year: Int?): Results {
        val query = title.trim()
        require(query.length in 1..180 && query.none { it.isISOControl() || it == '/' || it == '\\' })
        require(year == null || year in 1870..2100)
        guarded(selection) { Unit }
        val rows = catalog.search(query, kind, year).filter { it.id.kind == kind }.distinctBy { it.id }.take(20)
        currentCoroutineContext().ensureActive()
        return guarded(selection) { Results(selection, rows.map { it.id }.toSet(), rows.toList()) }
    }

    suspend fun details(selection: Selection, results: Results?, id: MetadataId): MetadataDetails {
        require(id == selection.current || (results?.selection === selection && id in results.admitted))
        guarded(selection) { Unit }
        val result = catalog.details(id)
        check(result.match.id == id) { "Unexpected metadata identity" }
        currentCoroutineContext().ensureActive()
        return guarded(selection) { result }
    }

    suspend fun preview(selection: Selection, results: Results?, id: MetadataId): Preview {
        val info = details(selection, results, id)
        return guarded(selection) {
            Preview(selection, info, info.seasons.map { it.number }.filter { it in 0..1000 }.toSet())
        }
    }

    suspend fun verify(preview: Preview) = verify(preview.selection)

    /** Only seasons actually returned for an admitted TV identity can be queried. */
    suspend fun episodes(preview: Preview, season: Int): List<MetadataEpisode> {
        val id = preview.details.match.id
        require(id.kind == MetadataKind.TV && season in preview.admittedSeasons)
        verify(preview)
        val rows = catalog.episodes(id, season).filter { it.number > 0 }
            .distinctBy { it.number }.take(100).sortedBy { it.number }
        currentCoroutineContext().ensureActive()
        return guarded(preview.selection) { rows.toList() }
    }

    /** Explicit user choice only, limited to the exact search result set. */
    suspend fun confirm(results: Results, chosen: MetadataId) {
        require(chosen in results.admitted)
        val selection = results.selection
        guarded(selection) { bindings.replace(selection.scope, selection.current, chosen) }
    }

    suspend fun unbind(selection: Selection) {
        guarded(selection) { bindings.replace(selection.scope, selection.current, null) }
    }
}
