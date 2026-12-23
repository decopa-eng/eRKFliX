package dev.jdtech.jellyfin.player.local.domain

/**
 * CE (#1024): the tag of a `MediaItem` that plays a file directly: the frame rate of its video
 * stream as the server says it ([fps] > 0). ExoPlayer reads it when it plays tunneled and the
 * container names no frame rate (an mkv), so that it can still vote for the video's rate on the
 * surface. A transcode and a download have no tag.
 */
data class ServerFrameRate(val fps: Float)
