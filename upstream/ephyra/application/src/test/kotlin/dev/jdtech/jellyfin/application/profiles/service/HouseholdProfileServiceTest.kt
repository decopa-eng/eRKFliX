package dev.jdtech.jellyfin.application.profiles.service

import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdMediaKey
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HouseholdProfileServiceTest {
    private class Store : HouseholdProfileStore {
        var state = HouseholdProfiles()
        override suspend fun read() = state
        override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles {
            state = transform(state)
            return state
        }
    }

    @Test
    fun `four independent profiles preserve captured playback identity and source editions`() = runBlocking {
        var id = 0
        val service = HouseholdProfileService(Store()) { (++id).toString() }
        repeat(4) { service.create("Profile " + it) }
        val a = HouseholdMediaKey("jellyfin:home", "item", "cut1")
        val b = a.copy(edition = "cut2")
        val c = a.copy(provider = "another:library")
        service.setFavorite("1", a, true)
        service.select("2")
        service.recordPlayback("1", a, 120, false)
        service.recordPlayback("2", a, 240, true)
        service.recordPlayback("1", b, 99, false)
        service.recordPlayback("1", c, 42, false)
        val state = service.snapshot()
        assertEquals(4, state.profiles.size)
        assertEquals("2", state.activeId)
        assertEquals(4, state.viewing.size)
        assertEquals(120L, state.viewing.single { it.profileId == "1" && it.media == a }.positionMs)
        assertTrue(state.viewing.single { it.profileId == "1" && it.media == a }.favorite)
        assertTrue(state.viewing.single { it.profileId == "2" }.watched)
    }

    @Test
    fun `deletion only removes target profile and its own history`() = runBlocking {
        var id = 0
        val service = HouseholdProfileService(Store()) { (++id).toString() }
        service.create("One")
        service.create("Two")
        val media = HouseholdMediaKey("local", "item")
        service.recordPlayback("1", media, 20, false)
        service.recordPlayback("2", media, 30, false)
        service.delete("1")
        assertEquals("2", service.snapshot().activeId)
        assertEquals("2", service.snapshot().viewing.single().profileId)
        assertFailsWith<IllegalArgumentException> { service.recordPlayback("1", media, 5, false) }
        service.delete("2")
        assertEquals(HouseholdProfiles(), service.snapshot())
    }

    @Test
    fun `local favorites and checkpoints remain independent across profiles`() = runBlocking {
        var id = 0
        val service = HouseholdProfileService(Store()) { (++id).toString() }
        service.create("One")
        service.create("Two")
        val media = HouseholdMediaKey("local-document", "hash")
        service.recordPlayback("1", media, 1234, false)
        service.setFavorite("1", media, true)
        service.select("2")
        service.recordPlayback("2", media, 5678, false)
        service.recordPlayback("1", media, 2222, false)
        val records = service.snapshot().viewing.associateBy { it.profileId }
        assertTrue(records.getValue("1").favorite)
        assertEquals(2222L, records.getValue("1").positionMs)
        assertEquals(false, records.getValue("2").favorite)
        assertEquals(5678L, records.getValue("2").positionMs)
        service.setFavorite("1", media, false)
        assertEquals(2222L, service.snapshot().viewing.single { it.profileId == "1" }.positionMs)
        assertEquals(false, service.snapshot().viewing.single { it.profileId == "1" }.favorite)
    }

    @Test
    fun `invalid state changes are rejected without modifying the store`() = runBlocking {
        val service = HouseholdProfileService(Store()) { "1" }
        service.create("One")
        val original = service.snapshot()
        assertFailsWith<IllegalArgumentException> { service.create("Duplicate id") }
        assertFailsWith<IllegalArgumentException> { service.rename("1", " ") }
        assertFailsWith<IllegalArgumentException> { service.select("missing") }
        assertFailsWith<IllegalArgumentException> {
            service.recordPlayback("1", HouseholdMediaKey("local", "item"), -1, false)
        }
        assertEquals(original, service.snapshot())
    }
}
