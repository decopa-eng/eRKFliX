package dev.jdtech.jellyfin.application.settings.port

/**
 * #969: the "Are you still watching?" prompt as the user set it, read again on each call. The
 * thresholds only count while [enabled] is on; the player clamps them.
 */
interface StillWatchingSettings {
    /** Whether the prompt is on at all. */
    val enabled: Boolean

    /** After how many episodes in a row the prompt shows; 0 turns this count off. */
    val afterEpisodes: Int

    /** After how many minutes without input the prompt shows; 0 turns this count off. */
    val afterMinutes: Int

    /** How long the prompt waits for an answer, in seconds. */
    val promptTimeoutSeconds: Int
}
