package dev.jdtech.jellyfin.application.metadata.service

import dev.jdtech.jellyfin.application.metadata.port.*
import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.metadata.model.*
import dev.jdtech.jellyfin.domain.metadata.port.MetadataCatalog
import dev.jdtech.jellyfin.domain.profiles.model.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class TmdbSessionControllerTest {
    private class Fixture {
        var household = HouseholdProfiles()
        var token: String? = null
        var attribution = true
        var failArtwork = false
        var failRevoke = false
        var artwork = false
        var invalidations = 0
        var writes = 0
        var revokes = 0
        val profiles = HouseholdProfileService(object : HouseholdProfileStore {
            override suspend fun read() = household
            override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles {
                household = transform(household); return household
            }
        }, newId = { "one" })
        val scope = LocalMetadataScope("one", HouseholdMediaKey("local-document", "a".repeat(64)))
        val service = LocalMetadataService(profiles, object : LocalMetadataBindings {
            override suspend fun find(scope: LocalMetadataScope): MetadataId? = null
            override suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?) = Unit
            override suspend fun removeProfile(profileId: String) = Unit
        }, object : MetadataCatalog {
            override suspend fun search(title: String, kind: MetadataKind, year: Int?) = emptyList<MetadataMatch>()
            override suspend fun details(id: MetadataId): MetadataDetails = error("no network")
            override suspend fun episodes(series: MetadataId, season: Int) = emptyList<MetadataEpisode>()
        })
        val controller = TmdbSessionController(service, object : TmdbCredentialStore {
            override suspend fun read() = token
            override suspend fun provision(token: String) { this@Fixture.token = token; writes++ }
            override suspend fun revoke() { revokes++; if (failRevoke) error("synthetic"); token = null }
        }, object : TmdbSessionResources {
            override fun invalidateMetadata() { invalidations++ }
            override fun enableArtwork() { artwork = true }
            override suspend fun disableArtwork() { artwork = false; if (failArtwork) error("synthetic") }
        }, { attribution })
        suspend fun init() {
            profiles.create("One")
            profiles.recordPlayback("one", scope.media, 12, false)
        }
    }

    @Test fun savedTokenDoesNotAutomaticallyEnable(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.token = "saved-token"
        assertEquals(TmdbSessionController.State.DISABLED, f.controller.state.value)
        assertFailsWith<IllegalStateException> { f.service.open(f.scope) }
        f.controller.activate()
        assertEquals(TmdbSessionController.State.ENABLED, f.controller.state.value)
        assertTrue(f.artwork)
        f.service.open(f.scope)
        assertEquals(0, f.writes)
    }

    @Test fun missingAttributionPreventsProvisionAndNetworkAdmission(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.attribution = false
        assertFailsWith<IllegalStateException> { f.controller.activate("synthetic") }
        assertEquals(0, f.writes)
        assertFalse(f.artwork)
        assertFailsWith<IllegalStateException> { f.service.open(f.scope) }
    }

    @Test fun rotateInvalidatesEvenIdenticalTokenAndRevokeCloses(): Unit = runBlocking {
        val f = Fixture(); f.init()
        f.controller.activate("synthetic")
        val old = f.service.open(f.scope)
        f.controller.activate("synthetic")
        assertFailsWith<IllegalStateException> { f.service.verify(old) }
        val current = f.service.open(f.scope)
        f.controller.revoke()
        assertFailsWith<IllegalStateException> { f.service.verify(current) }
        assertNull(f.token)
        assertFalse(f.artwork)
        assertEquals(2, f.writes)
        assertEquals(3, f.invalidations)
    }

    @Test fun missingCredentialLeavesAllFeaturesDisabled(): Unit = runBlocking {
        val f = Fixture(); f.init()
        assertFailsWith<IllegalStateException> { f.controller.activate() }
        assertEquals(TmdbSessionController.State.DISABLED, f.controller.state.value)
        assertFalse(f.artwork)
        assertFailsWith<IllegalStateException> { f.service.open(f.scope) }
    }

    @Test fun cleanupFailureStillRevokesAndRequiresExplicitRecovery(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.controller.activate("synthetic")
        f.failArtwork = true
        assertFailsWith<IllegalStateException> { f.controller.revoke() }
        assertNull(f.token)
        assertEquals(1, f.revokes)
        assertEquals(TmdbSessionController.State.CLEANUP_REQUIRED, f.controller.state.value)
        assertFailsWith<IllegalStateException> { f.controller.activate("replacement") }
        f.failArtwork = false
        f.controller.revoke()
        assertEquals(TmdbSessionController.State.DISABLED, f.controller.state.value)
    }
}
