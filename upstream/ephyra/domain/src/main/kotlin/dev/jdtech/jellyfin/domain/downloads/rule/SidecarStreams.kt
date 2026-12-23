package dev.jdtech.jellyfin.domain.downloads.rule

import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType

// Which streams a download keeps as files of their own next to the video (#573; ADR 0003 step 8).

/**
 * The streams of a source that are downloaded as files of their own next to the video: the external
 * ones, and every subtitle of a transcoded source. A transcode carries no subtitle track, so the
 * server hands each embedded subtitle out as an external delivery for that request.
 */
fun ItemSource.sidecarStreams(): List<MediaStream> = mediaStreams.filter {
    it.isExternal || (transcoded && it.type == MediaStreamType.SUBTITLE)
}

/**
 * The server's stream a stored external track was downloaded from. No id links the two, so the
 * type, language, codec and title must match; the first that does is taken.
 */
fun List<MediaStream>.sidecarFor(
    type: MediaStreamType,
    language: String,
    codec: String,
    title: String,
): MediaStream? = firstOrNull {
    it.type == type && it.language == language && it.codec == codec && it.title == title
}
