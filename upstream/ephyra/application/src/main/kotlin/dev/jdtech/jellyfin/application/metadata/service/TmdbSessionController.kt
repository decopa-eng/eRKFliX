package dev.jdtech.jellyfin.application.metadata.service

import dev.jdtech.jellyfin.application.metadata.port.TmdbCredentialStore
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindingRecovery
import dev.jdtech.jellyfin.application.metadata.port.TmdbSessionResources
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One app-scoped controller. Starts disabled after every process restart.
 * A saved token is not consent. Explicit enable/resume must follow the
 * approved attribution UI. Token never appears in observable state.
 */
class TmdbSessionController(
    private val selection: LocalMetadataService,
    private val credentials: TmdbCredentialStore,
    private val resources: TmdbSessionResources,
    private val attributionReady: () -> Boolean,
    private val recovery: LocalMetadataBindingRecovery? = null,
) {
    enum class State { DISABLED, ENABLED, CLEANUP_REQUIRED }
    private val gate = Mutex()
    private val mutableState = MutableStateFlow(State.DISABLED)
    val state = mutableState.asStateFlow()
    val canActivate: Boolean get() = attributionReady()

    // Complete local teardown even on cancellation. Independently attempt
    // every cleanup; no successful state if one fails. Do not log exceptions.
    private suspend fun shutdown(revoke: Boolean) = withContext(NonCancellable) {
        mutableState.value = State.DISABLED
        var failed = false
        suspend fun attempt(action: suspend () -> Unit) {
            try { action() } catch (_: Exception) { failed = true }
        }
        attempt { selection.disable() }
        attempt { resources.invalidateMetadata() }
        attempt { resources.disableArtwork() }
        if (revoke) attempt { credentials.revoke() }
        if (failed) {
            mutableState.value = State.CLEANUP_REQUIRED
            error("TMDB cleanup incomplete")
        }
    }

    /** New token may be written only by an explicit action on a compliant UI. */
    suspend fun activate(token: String? = null): Unit = gate.withLock {
        check(attributionReady()) { "TMDB attribution unavailable" }
        check(mutableState.value != State.CLEANUP_REQUIRED) { "TMDB cleanup required" }
        if (token != null) require(token.length in 1..4096 && token.all { it.code in 33..126 })
        shutdown(revoke = false)
        try {
            if (token != null) credentials.provision(token)
            check(!credentials.read().isNullOrBlank()) { "TMDB credential required" }
            resources.enableArtwork()
            selection.enable()
            currentCoroutineContext().ensureActive()
            mutableState.value = State.ENABLED
        } catch (e: Exception) {
            // No partial activation; caller may explicitly revoke a retained token.
            shutdown(revoke = false)
            throw e
        }
    }

    suspend fun recoveryStatus(profileId: String?): LocalMetadataBindingRecovery.Status = gate.withLock {
        selection.recoveryStatus(profileId, checkNotNull(recovery))
    }

    /** Explicit confirmed maintenance only; does not remove credentials.
     * Revalidate both corruption and profile authority before touching the file. */
    suspend fun recoverCorruptBindings(profileId: String?): Boolean = gate.withLock {
        val adapter = checkNotNull(recovery)
        if (selection.recoveryStatus(profileId, adapter) != LocalMetadataBindingRecovery.Status.CORRUPT) {
            return@withLock false
        }
        shutdown(revoke = false)
        selection.resetCorruptBindings(profileId, adapter)
    }

    /** Explicit local revocation removes token and owned artwork, not viewing data. */
    suspend fun revoke(): Unit = gate.withLock { shutdown(revoke = true) }
}
