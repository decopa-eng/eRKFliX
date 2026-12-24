package dev.jdtech.jellyfin.domain.catalog.rule

import dev.jdtech.jellyfin.domain.common.model.toItemId
import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.common.model.toUserId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PersonalSuggestionRankerTest {
    private val account = SuggestionAccount("home".toServerId(), "a".toUserId())
    private val candidates = listOf(
        SuggestionCandidate(account, "comedy".toItemId(), listOf("Comedy")),
        SuggestionCandidate(account, "scifi".toItemId(), listOf("SCI-FI")),
        SuggestionCandidate(account, "unknown".toItemId(), emptyList()),
    )
    private val favorite = TasteEvidence(account, "seen".toItemId(), listOf("Sci-fi"), true, false)
    private val watched = TasteEvidence(account, "seen2".toItemId(), listOf("Comedy"), false, true)

    private fun rank(evidence: List<TasteEvidence>) =
        PersonalSuggestionRanker.rank(account, evidence, candidates)

    @Test
    fun favoritesOutweighWatchedItems() {
        assertEquals(listOf("scifi", "comedy", "unknown").map { it.toItemId() }, rank(listOf(favorite, watched)))
    }

    @Test
    fun coldStartAndUnwatchedNonFavoriteKeepServerOrder() {
        assertEquals(candidates.map { it.itemId }, rank(emptyList()))
        assertEquals(candidates.map { it.itemId }, rank(listOf(watched.copy(watched = false))))
    }

    @Test
    fun sameServerDifferentUserAndSameUserDifferentServerCannotTrainModel() {
        assertEquals(candidates.map { it.itemId }, rank(listOf(
            favorite.copy(account = SuggestionAccount("home".toServerId(), "b".toUserId())),
            favorite.copy(account = SuggestionAccount("other".toServerId(), "a".toUserId())),
        )))
    }

    @Test
    fun duplicateEvidenceDoesNotAmplifyTaste() {
        assertEquals(rank(listOf(favorite, watched)), rank(listOf(favorite, watched, watched, watched, watched)))
        assertEquals(rank(listOf(favorite)), rank(listOf(favorite.copy(genres = listOf("SCI-FI", "sci-fi", " Sci-fi ")))))
    }

    @Test
    fun TurkishMetadataCaseMatches() {
        val items = listOf(
            SuggestionCandidate(account, "other".toItemId(), listOf("Drama")),
            SuggestionCandidate(account, "tr".toItemId(), listOf("IŞIK")),
        )
        assertEquals(listOf("tr", "other").map { it.toItemId() }, PersonalSuggestionRanker.rank(
            account, listOf(favorite.copy(genres = listOf("ışık"))), items,
        ))
    }

    @Test
    fun rejectsForeignOrDuplicateCandidatesAndOversizedInputs() {
        assertFailsWith<IllegalArgumentException> {
            PersonalSuggestionRanker.rank(account, emptyList(), candidates + candidates.first().copy(
                account = SuggestionAccount("home".toServerId(), "b".toUserId()),
            ))
        }
        assertFailsWith<IllegalArgumentException> {
            PersonalSuggestionRanker.rank(account, emptyList(), candidates + candidates.first())
        }
        assertFailsWith<IllegalArgumentException> {
            rank(List(201) { favorite })
        }
    }
}
