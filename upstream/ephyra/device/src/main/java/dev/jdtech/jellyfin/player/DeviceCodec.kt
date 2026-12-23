/*
 * Ported from jellyfin-android (https://github.com/jellyfin/jellyfin-android),
 * file: app/src/main/java/org/jellyfin/mobile/player/deviceprofile/DeviceCodec.kt
 *
 * jellyfin-android is licensed under GPL-2.0; Findroid is likewise GPL-licensed,
 * so this port is compatible.
 */
package dev.jdtech.jellyfin.player

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import android.util.Range
import dev.jdtech.jellyfin.player.CodecHelpers.getAudioCodec
import dev.jdtech.jellyfin.player.CodecHelpers.getAudioProfile
import dev.jdtech.jellyfin.player.CodecHelpers.getVideoCodec
import dev.jdtech.jellyfin.player.CodecHelpers.getVideoLevel
import dev.jdtech.jellyfin.player.CodecHelpers.getVideoProfile
import kotlin.math.max

internal sealed class DeviceCodec(
    val name: String,
    val mimeType: String,
    val profiles: Set<String>,
    val maxBitrate: Int,
) {
    class Video(
        name: String,
        mimeType: String,
        profiles: Set<String>,
        private val levels: Set<Int>,
        maxBitrate: Int,
    ) : DeviceCodec(name, mimeType, profiles, maxBitrate) {

        /**
         * CE (#1061): the highest level of any profile, in the server's numbering, or null when
         * [CodecHelpers.getVideoLevel] has no number for this codec's levels.
         */
        val maxLevel: Int?
            get() = levels.maxOrNull()

        fun mergeCodec(codecToMerge: Video): Video =
            Video(
                name = name,
                mimeType = mimeType,
                profiles = profiles + codecToMerge.profiles,
                levels = levels + codecToMerge.levels,
                maxBitrate = max(maxBitrate, codecToMerge.maxBitrate),
            )
    }

    class Audio(
        name: String,
        mimeType: String,
        profiles: Set<String>,
        maxBitrate: Int,
        private val maxChannels: Int,
        private val maxSampleRate: Int?,
    ) : DeviceCodec(name, mimeType, profiles, maxBitrate) {

        fun mergeCodec(codecToMerge: Audio): Audio =
            Audio(
                name = name,
                mimeType = mimeType,
                profiles = profiles + codecToMerge.profiles,
                maxBitrate = max(maxBitrate, codecToMerge.maxBitrate),
                maxChannels = max(maxChannels, codecToMerge.maxChannels),
                maxSampleRate =
                    when {
                        maxSampleRate != null ->
                            when {
                                codecToMerge.maxSampleRate != null ->
                                    max(maxSampleRate, codecToMerge.maxSampleRate)
                                else -> maxSampleRate
                            }
                        else -> codecToMerge.maxSampleRate
                    },
            )
    }

    companion object {
        fun from(codecCapabilities: CodecCapabilities): DeviceCodec? {
            val mimeType = codecCapabilities.mimeType

            // Check if this mimeType represents a video or audio codec
            val videoCodec = getVideoCodec(mimeType)
            val audioCodec = getAudioCodec(mimeType)
            return when {
                videoCodec != null -> {
                    val profiles = HashSet<String>()
                    val levels = HashSet<Int>()
                    // CE (#1061): a Dolby Vision decoder counts as HEVC, but its level constants
                    // are Dolby Vision levels, whose bits read as low HEVC levels. Its limits are
                    // in ProbedCodecs.dolbyVisionProfiles instead.
                    val hasCodecLevels =
                        !mimeType.equals(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, ignoreCase = true)
                    for (profileLevel in codecCapabilities.profileLevels) {
                        getVideoProfile(videoCodec, profileLevel.profile)?.let(profiles::add)
                        if (hasCodecLevels) {
                            getVideoLevel(videoCodec, profileLevel.level)?.let(levels::add)
                        }
                    }

                    Video(
                        name = videoCodec,
                        mimeType = mimeType,
                        profiles = profiles,
                        levels = levels,
                        maxBitrate = codecCapabilities.videoCapabilities?.bitrateRange?.upper ?: 0,
                    )
                }
                audioCodec != null -> {
                    val profiles = HashSet<String>()
                    for (profileLevel in codecCapabilities.profileLevels) {
                        getAudioProfile(audioCodec, profileLevel.profile)?.let(profiles::add)
                    }

                    Audio(
                        name = audioCodec,
                        mimeType = mimeType,
                        profiles = profiles,
                        maxBitrate = codecCapabilities.audioCapabilities?.bitrateRange?.upper ?: 0,
                        maxChannels =
                            codecCapabilities.audioCapabilities?.maxInputChannelCount ?: 0,
                        maxSampleRate =
                            codecCapabilities.audioCapabilities
                                ?.supportedSampleRateRanges
                                ?.maxOfOrNull(Range<Int>::getUpper),
                    )
                }
                else -> null
            }
        }
    }
}
