package dev.jdtech.jellyfin.domain.catalog.rule

import dev.jdtech.jellyfin.domain.common.model.ItemId
import dev.jdtech.jellyfin.domain.common.model.ServerId
import dev.jdtech.jellyfin.domain.common.model.UserId
import java.text.Normalizer

/** Account identity is explicit: an item ID or user name alone is not a scope. */
data class SuggestionAccount(val serverId: ServerId, val userId: UserId) {
    init { require(serverId.value.isNotBlank() && userId.value.isNotBlank()) }
}

data class TasteEvidence(
    val account: SuggestionAccount,
    val itemId: ItemId,
    val genres: List<String>,
    val favorite: Boolean,
    val watched: Boolean,
)

data class SuggestionCandidate(
    val account: SuggestionAccount,
    val itemId: ItemId,
    val genres: List<String>,
)

/** Local genre-preference learning, with no retained model or network calls.
 * Only reorder the supplied authorized catalog; do not discover or admit new content.
 */
object PersonalSuggestionRanker {
    const val MAX_ITEMS = 200
    private const val MAX_GENRES = 32

    private fun normalized(genres: List<String>): Set<String> = genres.asSequence()
        .take(MAX_GENRES)
        .filter { it.length <= 320 && it.none { c -> c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() } }
        .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC).lowercase()
            .replace('\u0131', 'i').replace("\u0307", "") }
        .filter { it.isNotEmpty() && it.length <= 80 }
        .toSet()

    fun rank(
        account: SuggestionAccount,
        evidence: List<TasteEvidence>,
        candidates: List<SuggestionCandidate>,
    ): List<ItemId> {
        require(evidence.size <= MAX_ITEMS && candidates.size <= MAX_ITEMS)
        require(candidates.all { it.account == account && it.itemId.value.isNotBlank() })
        require(candidates.map { it.itemId }.distinct().size == candidates.size)
        val weights = mutableMapOf<String, Int>()
        // Each item contributes at most once; duplicate metadata must not amplify a taste.
        val own = evidence.filter { it.account == account && it.itemId.value.isNotBlank() }
        for (records in own.groupBy { it.itemId }.values) {
            val weight = (if (records.any { it.favorite }) 3 else 0) +
                (if (records.any { it.watched }) 1 else 0)
            if (weight == 0) continue
            // Contradictory metadata must not depend on the order of server rows.
            // Empty/invalid rows do not invent preferences. Only genres shared
            // by every nonempty valid record contribute once per item.
            val sets = records.map { normalized(it.genres) }.filter { it.isNotEmpty() }
            val agreed = sets.reduceOrNull { left, right -> left intersect right }.orEmpty()
            for (genre in agreed) {
                weights[genre] = (weights[genre] ?: 0) + weight
            }
        }
        if (weights.isEmpty()) return candidates.map { it.itemId }
        // Mean affinity limits the effect of a large number of genres. Unknown
        // metadata stays neutral. Stable sort retains server order for ties.
        return candidates.sortedByDescending { candidate ->
            val genres = normalized(candidate.genres)
            if (genres.isEmpty()) 0.0 else genres.sumOf { weights[it] ?: 0 }.toDouble() / genres.size
        }.map { it.itemId }
    }
}
