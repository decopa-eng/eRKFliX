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
        var corrupt = false
        var resets = 0
        var failReset = false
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
        }, { attribution }, object : LocalMetadataBindingRecovery {
            override suspend fun status() = if (corrupt) LocalMetadataBindingRecovery.Status.CORRUPT
                else LocalMetadataBindingRecovery.Status.HEALTHY
            override suspend fun resetCorrupt(): Boolean {
                check(!failReset)
                if (!corrupt) return false
                resets++
                corrupt = false
                return true
            }
        })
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
    @Test fun confirmedRecoveryDisablesSessionAndRetainsCredential(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.controller.activate("synthetic")
        val before = f.household
        val old = f.service.open(f.scope)
        f.corrupt = true
        assertEquals(LocalMetadataBindingRecovery.Status.CORRUPT, f.controller.recoveryStatus("one"))
        assertEquals(0, f.resets)
        assertTrue(f.controller.recoverCorruptBindings("one"))
        assertEquals(TmdbSessionController.State.DISABLED, f.controller.state.value)
        assertFailsWith<IllegalStateException> { f.service.verify(old) }
        assertEquals("synthetic", f.token)
        assertFalse(f.artwork)
        assertEquals(before, f.household)
        assertFalse(f.controller.recoverCorruptBindings("one"))
        assertEquals(1, f.resets)
    }

    @Test fun recoveryRequiresCurrentAccessibleProfileOrEmptyHousehold(): Unit = runBlocking {
        val f = Fixture()
        f.corrupt = true
        assertTrue(f.controller.recoverCorruptBindings(null))
        f.init()
        f.corrupt = true
        assertFailsWith<IllegalArgumentException> { f.controller.recoverCorruptBindings(null) }
        assertFailsWith<IllegalArgumentException> { f.controller.recoverCorruptBindings("other") }
        f.profiles.changePin("one", null, "1234")
        f.profiles.lockActive()
        assertFailsWith<IllegalArgumentException> { f.controller.recoverCorruptBindings("one") }
        assertEquals(1, f.resets)
        f.profiles.unlockAndSelect("one", "1234")
        assertTrue(f.controller.recoverCorruptBindings("one"))
        assertEquals(2, f.resets)
    }

    @Test fun failedRecoveryLeavesMetadataDisabledAndCanRetry(): Unit = runBlocking {
        val f = Fixture(); f.init(); f.controller.activate("synthetic")
        f.corrupt = true
        f.failReset = true
        assertFailsWith<IllegalStateException> { f.controller.recoverCorruptBindings("one") }
        assertEquals(TmdbSessionController.State.DISABLED, f.controller.state.value)
        assertFalse(f.artwork)
        assertTrue(f.corrupt)
        assertEquals(0, f.resets)
        f.failReset = false
        assertTrue(f.controller.recoverCorruptBindings("one"))
    }
}
