package dev.jdtech.jellyfin.application.playback.service

import dev.jdtech.jellyfin.domain.catalog.model.ItemSource
import dev.jdtech.jellyfin.domain.catalog.model.ItemSourceType

/**
 * #970 (step 15): the stream [ResolvePlayback] found for an item. The player builds its item from
 * it; `player/local` keeps that mapping.
 *
 * @property source the version that plays: a finished download, or a source of the server.
 * @property cap the cap the server was asked with, in bits per second (0 for the original), or null
 *   for a download, which has no cap to follow.
 *
 * Only `application` makes one ([ResolvePlayback] and [TranscodeAudio]): [ResolvePlayback] returns
 * a local source only when it is a finished download, so [downloaded] never names a download that
 * is still running.
 */
@ConsistentCopyVisibility
data class ResolvedStream internal constructor(val source: ItemSource, val cap: Int?) {
    /** A finished download plays, from the device. */
    val downloaded: Boolean
        get() = source.type == ItemSourceType.LOCAL

    /** Where it plays from: the server's URL, or the download's file. */
    val url: String
        get() = source.path

    /** Whether the server transcodes it. */
    val transcoded: Boolean
        get() = source.transcoded

    /** CE (#728): the server's play session of a transcode, which the reports name. */
    val playSessionId: String?
        get() = source.playSessionId
}
