package dev.jdtech.jellyfin.application.settings.port

/** #969: the settings Home reads, read again on each call. */
interface HomeSettings {
    /**
     * Whether Continue Watching and Next Up show the episode's own image instead of the series'
     * thumb (#608). The header of the episode page follows it too (#630).
     */
    val episodeImages: Boolean

    /** Whether Home shows the rows of the last visit while the server answers (#251). */
    val cacheRows: Boolean
}
