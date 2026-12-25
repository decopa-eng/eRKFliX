package dev.jdtech.jellyfin.application.metadata.service

import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindings
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdBackup
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfile
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdViewingState
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class LocalMetadataLifecycleTest {
    private class Store : HouseholdProfileStore {
        var state = HouseholdProfiles()
        var failWrite = false
        override suspend fun read() = state
        override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles {
            check(!failWrite)
            state = transform(state)
            return state
        }
    }
    private class Bindings : LocalMetadataBindings {
        val values = mutableMapOf<LocalMetadataScope, MetadataId>()
        var fail = false
        val removed = mutableListOf<Set<String>>()
        override suspend fun find(scope: LocalMetadataScope) = values[scope]
        override suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?) {
            check(values[scope] == expected)
            if (chosen == null) values.remove(scope) else values[scope] = chosen
        }
        override suspend fun removeProfile(profileId: String) = removeProfiles(setOf(profileId))
        override suspend fun removeProfiles(profileIds: Set<String>) {
            check(!fail)
            removed.add(profileIds.toSet())
            values.keys.removeAll { it.profileId in profileIds }
        }
    }
    private class Fixture {
        val store = Store()
        val bindings = Bindings()
        var id = "one"
        val service = HouseholdProfileService(store, metadataBindings = bindings, newId = { id })
        val media = HouseholdMediaKey("local-document", "a".repeat(64))
        val first = LocalMetadataScope("one", media)
        val second = LocalMetadataScope("two", media)
        val movie = MetadataId(MetadataKind.MOVIE, 42)
        suspend fun createTwo() {
            service.create("One")
            id = "two"
            service.create("Two")
            service.recordPlayback("one", media, 15, false)
            service.recordPlayback("two", media, 30, true)
            bindings.values[first] = movie
            bindings.values[second] = movie
        }
    }

    @Test fun deletionPurgesOnlyTargetBeforeReuse(): Unit = runBlocking {
        val f = Fixture()
        f.createTwo()
        f.service.delete("one")
        assertNull(f.bindings.find(f.first))
        assertEquals(f.movie, f.bindings.find(f.second))
        assertEquals(30L, f.service.snapshot().viewing.single().positionMs)
        f.id = "one"
        f.service.create("New profile")
        assertNull(f.bindings.find(f.first))
    }

    @Test fun restorePurgesImportedIdsInOneOperation(): Unit = runBlocking {
        val f = Fixture()
        f.bindings.values[f.first] = f.movie
        f.bindings.values[f.second] = f.movie
        val unrelated = LocalMetadataScope("three", f.media)
        f.bindings.values[unrelated] = f.movie
        val imported = HouseholdProfiles(
            profiles = listOf(HouseholdProfile("one", "Restored"), HouseholdProfile("two", "Second")),
            activeId = "one", viewing = listOf(HouseholdViewingState("one", f.media, 12)))
        f.service.restoreEmptyHousehold(HouseholdBackup.encode(imported))
        assertEquals(listOf(setOf("one", "two")), f.bindings.removed)
        assertNull(f.bindings.find(f.first))
        assertNull(f.bindings.find(f.second))
        assertEquals(f.movie, f.bindings.find(unrelated))
        assertEquals(imported, f.service.snapshot())
    }

    @Test fun failedCleanupPreservesHouseholdAndUnrelatedBinding(): Unit = runBlocking {
        val f = Fixture()
        f.createTwo()
        val before = f.service.snapshot()
        f.bindings.fail = true
        assertFailsWith<IllegalStateException> { f.service.delete("one") }
        assertEquals(before, f.service.snapshot())
        assertEquals(f.movie, f.bindings.find(f.first))
        assertEquals(f.movie, f.bindings.find(f.second))
    }

    @Test fun failedHouseholdCommitCannotReattachPurgedBinding(): Unit = runBlocking {
        val f = Fixture()
        f.createTwo()
        val before = f.service.snapshot()
        f.store.failWrite = true
        assertFailsWith<IllegalStateException> { f.service.delete("one") }
        assertEquals(before, f.service.snapshot())
        assertNull(f.bindings.find(f.first))
        assertEquals(f.movie, f.bindings.find(f.second))
        f.store.failWrite = false
        f.service.delete("one")
        assertNull(f.bindings.find(f.first))
    }
}
