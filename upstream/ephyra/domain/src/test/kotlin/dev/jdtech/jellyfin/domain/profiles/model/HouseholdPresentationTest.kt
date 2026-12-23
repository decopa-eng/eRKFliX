package dev.jdtech.jellyfin.domain.profiles.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class HouseholdPresentationTest {
    @Test
    fun `legacy profile without presentation reads safe defaults`() {
        val legacy = """{"id":"one","name":"One"}"""
        assertEquals(HouseholdPresentation(), Json.decodeFromString(HouseholdProfile.serializer(), legacy).presentation)
    }

    @Test
    fun `explicit choices round trip and invalid enum is rejected`() {
        val value = HouseholdProfile("one", "One", presentation = HouseholdPresentation(HouseholdAspect.STRETCH, HouseholdSubtitleSize.SMALL))
        val encoded = Json.encodeToString(HouseholdProfile.serializer(), value)
        assertEquals(value, Json.decodeFromString(HouseholdProfile.serializer(), encoded))
        assertFails { Json.decodeFromString(HouseholdProfile.serializer(), encoded.replace("STRETCH", "INVALID")) }
    }
}
