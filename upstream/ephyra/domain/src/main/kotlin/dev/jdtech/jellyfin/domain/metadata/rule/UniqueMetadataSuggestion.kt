package dev.jdtech.jellyfin.domain.metadata.rule

import dev.jdtech.jellyfin.domain.metadata.model.MetadataMatch
import java.text.Normalizer
import java.util.Locale

/** A suggestion, never permission to silently change a local media identity.
 * Exact normalized title and explicit year must identify one result only. */
fun uniqueMetadataSuggestion(title: String, year: Int?, results: List<MetadataMatch>): MetadataMatch? {
    if (year == null || title.isBlank()) return null
    fun normalized(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .trim().replace(Regex("\\s+"), " ")
    val query = normalized(title)
    return results.filter { it.year == year &&
        (normalized(it.title) == query || it.originalTitle?.let(::normalized) == query)
    }.distinctBy { it.id }.singleOrNull()
}
