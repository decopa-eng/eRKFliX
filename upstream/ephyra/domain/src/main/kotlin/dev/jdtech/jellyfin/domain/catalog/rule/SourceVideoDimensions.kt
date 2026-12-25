package dev.jdtech.jellyfin.domain.catalog.rule

import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.MediaStreamType

data class SourceVideoDimensions(val width: Int, val height: Int)

/**
 * Exact source metadata, not a bitrate-derived quality tier or decoded output.
 * Multiple video streams are ambiguous here: the source picker does not select
 * a stream within a version. Transcoding can change the eventual output size.
 */
fun reportedSourceVideoDimensions(source: ItemSource): SourceVideoDimensions? {
    val video = source.mediaStreams.singleOrNull { it.type == MediaStreamType.VIDEO } ?: return null
    val width = video.width ?: return null
    val height = video.height ?: return null
    return if (width > 0 && height > 0) SourceVideoDimensions(width,height) else null
}
