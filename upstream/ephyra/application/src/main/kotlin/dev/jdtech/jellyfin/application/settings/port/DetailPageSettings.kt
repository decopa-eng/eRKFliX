package dev.jdtech.jellyfin.application.settings.port

/**
 * #969: what the movie, show and episode pages show, under Settings > Interface. Read again on each
 * call.
 */
interface DetailPageSettings {
    /** Whether the pages show the cast and crew. */
    val castAndCrew: Boolean

    /** Whether the director and writers show under the overview (#510); needs [castAndCrew]. */
    val credits: Boolean

    /** Which parts of the server's metadata the pages show (#332). */
    val sections: DetailSections

    /** Whether a show's page on TV plays its theme song (#141). */
    val themeMusic: Boolean
}

/**
 * CE (#332): which parts of the server's metadata the detail pages show, each a switch under
 * Settings > Interface > Detail pages. A part that is off is cleared from the item before it
 * reaches the page, which already hides empty values, and its row is never requested.
 */
data class DetailSections(
    val criticRating: Boolean = true,
    val tagline: Boolean = true,
    val studios: Boolean = true,
    val airSchedule: Boolean = true,
    val watchHistory: Boolean = true,
    val externalLinks: Boolean = true,
    val extras: Boolean = true,
    val collections: Boolean = true,
    val similar: Boolean = true,
)
