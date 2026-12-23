package dev.jdtech.jellyfin.application.settings.port

/**
 * #969: the media segment settings (intro, outro, recap, …) of the local player and Cast, read
 * again on each call.
 */
interface MediaSegmentSettings {
    /**
     * The stored action per segment type, keyed by the type's name (`INTRO`, `OUTRO`, `RECAP`,
     * `PREVIEW`, `COMMERCIAL`), as the settings save it.
     */
    val actions: Map<String, String>

    /** How long the skip button shows after a segment starts, in seconds. */
    val skipButtonDurationSeconds: Long

    /** How close to the end the outro offers the next episode, in milliseconds. */
    val nextEpisodeThresholdMs: Long

    /** When an automatic skip happens: always, or in picture-in-picture only. */
    val autoSkipMode: String

    /** Whether the seek bar shows the segments (#681). */
    val onSeekBar: Boolean
}
