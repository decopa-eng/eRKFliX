package dev.jdtech.jellyfin.player.local.domain

import dev.jdtech.jellyfin.player.core.domain.models.PlayerItem
import kotlin.math.roundToInt

/**
 * CE (#1016): what the player plays now, for the line in its quality dialog. The quality options
 * only send the server a bitrate cap: a file under it plays as it is, and above it the server picks
 * the size of its transcode itself. So the line says which of the two plays, with the size the
 * engine decodes and the bitrate the server gives, and leaves out what is not known.
 */
data class NowPlaying(
    val kind: Kind,
    /** The decoded size as a resolution name, such as "1080p"; null before a frame is decoded. */
    val resolution: String?,
    /** The bitrate, such as "5 Mbps"; null when it is not known. */
    val bitrate: String?,
    /** True when [bitrate] is the most the stream carries, not the bitrate of the file. */
    val bitrateIsLimit: Boolean = false,
) {
    enum class Kind {
        /** The file on the server, as it is. */
        ORIGINAL,
        /** A transcode the server makes. */
        CONVERTED,
        /** A downloaded file on the device. */
        DOWNLOAD,
    }

    /** The words of the line, in the language of the app. */
    interface Words {
        val original: String
        val converted: String
        val download: String

        fun upTo(bitrate: String): String
    }

    /** The line, such as "Playing the original · 1080p · 5 Mbps". */
    fun text(words: Words): String =
        listOfNotNull(
                when (kind) {
                    Kind.ORIGINAL -> words.original
                    Kind.CONVERTED -> words.converted
                    Kind.DOWNLOAD -> words.download
                },
                resolution,
                bitrate?.let { if (bitrateIsLimit) words.upTo(it) else it },
            )
            .joinToString(SEPARATOR)

    companion object {
        const val SEPARATOR = " · "

        /**
         * What [item] plays, with the video size the engine reports ([videoWidth] by [videoHeight],
         * 0 when no frame is decoded yet).
         *
         * The bitrate of the original is the file's, as the server gives it. A transcode gets the
         * least of what the server says it encodes with and the cap it was asked for with, named as
         * a limit; when that is no less than the file's own bitrate it says nothing and is left out
         * (the server sends a codec-only transcode with a limit of 1 Gbps). A download has no
         * bitrate in the model.
         */
        fun of(item: PlayerItem, videoWidth: Int, videoHeight: Int): NowPlaying {
            val resolution = resolutionName(videoWidth, videoHeight)
            return when {
                item.streamCap == null -> NowPlaying(Kind.DOWNLOAD, resolution, bitrate = null)
                item.isTranscoded -> {
                    val limit =
                        listOfNotNull(item.transcodeBitrate, item.streamCap)
                            .filter { it > 0 }
                            .minOrNull()
                            ?.takeIf { limit ->
                                item.sourceBitrate.let { it == null || limit < it }
                            }
                    NowPlaying(
                        Kind.CONVERTED,
                        resolution,
                        limit?.let(::bitrateName),
                        bitrateIsLimit = true,
                    )
                }
                else ->
                    NowPlaying(
                        Kind.ORIGINAL,
                        resolution,
                        item.sourceBitrate?.takeIf { it > 0 }?.let(::bitrateName),
                    )
            }
        }

        /**
         * The resolution name of a video of [width] by [height]: the height it would have at 16:9
         * for a video as wide or wider (1920x800 is "1080p"), else its height (1440x1080 is
         * "1080p"). The shorter side counts, so a portrait video gets the same name. Null for an
         * unknown size.
         */
        fun resolutionName(width: Int, height: Int): String? {
            if (width <= 0 || height <= 0) return null
            val long = maxOf(width, height)
            val short = minOf(width, height)
            val lines = if (long.toLong() * 9 >= short.toLong() * 16) long * 9 / 16 else short
            return "${lines}p"
        }

        /**
         * A bitrate as people read it: "5 Mbps", "1.2 Mbps", "720 kbps". One decimal at most, with
         * a point in every language, as the quality options name them.
         */
        fun bitrateName(bitsPerSecond: Int): String {
            val kbps = (bitsPerSecond / 1000.0).roundToInt()
            if (kbps < 1000) return "$kbps kbps"
            val tenths = (bitsPerSecond / 100_000.0).roundToInt()
            val mbps = if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
            return "$mbps Mbps"
        }
    }
}
