package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.application.playback.service.transcodeAudioStreams
import dev.jdtech.jellyfin.domain.catalog.model.MediaStream
import dev.jdtech.jellyfin.player.core.domain.models.ServerAudioTrack

/**
 * CE (#596): the audio streams in [streams] a transcode can carry ([transcodeAudioStreams]), in the
 * file's order, as the audio dialog lists them while the server transcodes.
 */
fun serverAudioTracks(streams: List<MediaStream>): List<ServerAudioTrack> =
    transcodeAudioStreams(streams).mapNotNull { stream ->
        ServerAudioTrack(
            index = stream.index ?: return@mapNotNull null,
            title = stream.title.trim().ifEmpty { null },
            language = stream.language.trim().ifEmpty { null },
            codec = stream.codec.trim().ifEmpty { null },
            channels = stream.channels,
        )
    }
