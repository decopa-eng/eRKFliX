package dev.jdtech.jellyfin.domain.profiles.model

import kotlin.test.Test
import kotlin.test.assertEquals

class HouseholdLibraryQueryTest {
    private fun record(
        item: String,
        title: String? = null,
        profile: String = "one",
        provider: String = "local-document",
        position: Long = 0,
        favorite: Boolean = false,
        watched: Boolean = false,
        reopen: Boolean = false,
    ) = HouseholdViewingState(
        profileId = profile,
        media = HouseholdMediaKey(provider, item),
        positionMs = position,
        favorite = favorite,
        watched = watched,
        displayTitle = title,
        reopenAllowed = reopen,
    )

    @Test
    fun `library includes retained zero position records and isolates profiles and providers`() {
        val items = listOf(
            record("one", reopen = true),
            record("empty"),
            record("other", profile = "two", favorite = true),
            record("server", provider = "jellyfin", favorite = true),
            record("latest", position = 5),
        )
        assertEquals(listOf("latest", "one"), queryHouseholdLibrary(items, "one").map { it.media.item })
    }

    @Test
    fun `Turkish case and multiple search terms match titles without exposing other profiles`() {
        val items = listOf(
            record("a", "İSTANBUL Film.mp4", favorite = true),
            record("b", "IŞIK filmi.mp4", favorite = true),
            record("c", "İstanbul Film.mp4", profile = "two", favorite = true),
            record("d", favorite = true),
        )
        assertEquals(listOf("a"), queryHouseholdLibrary(items, "one", "istanbul FILM").map { it.media.item })
        assertEquals(listOf("b"), queryHouseholdLibrary(items, "one", "ışık").map { it.media.item })
    }

    @Test
    fun `filters distinguish in progress favorites and completed items`() {
        val items = listOf(
            record("paused", position = 50),
            record("completed", watched = true, position = 99, favorite = true),
            record("retained", reopen = true),
        )
        assertEquals(listOf("paused"), queryHouseholdLibrary(items, "one", filter = HouseholdLibraryFilter.IN_PROGRESS).map { it.media.item })
        assertEquals(listOf("completed"), queryHouseholdLibrary(items, "one", filter = HouseholdLibraryFilter.WATCHED).map { it.media.item })
        assertEquals(listOf("completed"), queryHouseholdLibrary(items, "one", filter = HouseholdLibraryFilter.FAVORITES).map { it.media.item })
    }
}
