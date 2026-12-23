/*
 * Ported from jellyfin-android (https://github.com/jellyfin/jellyfin-android),
 * file: app/src/main/java/org/jellyfin/mobile/player/deviceprofile/CodecHelpers.kt
 *
 * jellyfin-android is licensed under GPL-2.0; Findroid is likewise GPL-licensed,
 * so this port is compatible. The subtitle mime-type helper from the original
 * was dropped — Findroid does its own subtitle mime mapping in the player module.
 */
package dev.jdtech.jellyfin.player

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import dev.jdtech.jellyfin.domain.playback.model.DolbyVisionLimit

@Suppress("TooManyFunctions", "CyclomaticComplexMethod")
internal object CodecHelpers {
    fun getVideoCodec(mimeType: String): String? =
        when (mimeType) {
            MediaFormat.MIMETYPE_VIDEO_MPEG2 -> "mpeg2video"
            MediaFormat.MIMETYPE_VIDEO_H263 -> "h263"
            MediaFormat.MIMETYPE_VIDEO_MPEG4 -> "mpeg4"
            MediaFormat.MIMETYPE_VIDEO_AVC -> "h264"
            MediaFormat.MIMETYPE_VIDEO_HEVC,
            MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> "hevc"
            MediaFormat.MIMETYPE_VIDEO_VP8 -> "vp8"
            MediaFormat.MIMETYPE_VIDEO_VP9 -> "vp9"
            MediaFormat.MIMETYPE_VIDEO_AV1 -> "av1"
            else -> null
        }

    fun getAudioCodec(mimeType: String): String? =
        when (mimeType) {
            MediaFormat.MIMETYPE_AUDIO_AAC -> "aac"
            MediaFormat.MIMETYPE_AUDIO_AC3 -> "ac3"
            MediaFormat.MIMETYPE_AUDIO_AMR_WB,
            MediaFormat.MIMETYPE_AUDIO_AMR_NB -> "3gpp"
            MediaFormat.MIMETYPE_AUDIO_EAC3 -> "eac3"
            MediaFormat.MIMETYPE_AUDIO_FLAC -> "flac"
            MediaFormat.MIMETYPE_AUDIO_MPEG -> "mp3"
            MediaFormat.MIMETYPE_AUDIO_OPUS -> "opus"
            MediaFormat.MIMETYPE_AUDIO_RAW -> "raw"
            MediaFormat.MIMETYPE_AUDIO_VORBIS -> "vorbis"
            else -> null
        }

    fun getVideoProfile(codec: String, profile: Int): String? =
        when (codec) {
            "mpeg2video" -> getMPEG2VideoProfile(profile)
            "h263" -> getH263Profile(profile)
            "mpeg4" -> getMPEG4Profile(profile)
            "h264" -> getAVCProfile(profile)
            "hevc" -> getHEVCProfile(profile)
            "vp8" -> getVP8Profile(profile)
            "vp9" -> getVP9Profile(profile)
            "av1" -> getAV1Profile(profile)
            else -> null
        }

    private fun getMPEG2VideoProfile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.MPEG2ProfileSimple -> "simple profile"
            CodecProfileLevel.MPEG2ProfileMain -> "main profile"
            CodecProfileLevel.MPEG2Profile422 -> "422 profile"
            CodecProfileLevel.MPEG2ProfileSNR -> "snr profile"
            CodecProfileLevel.MPEG2ProfileSpatial -> "spatial profile"
            CodecProfileLevel.MPEG2ProfileHigh -> "high profile"
            else -> null
        }

    private fun getH263Profile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.H263ProfileBaseline -> "baseline"
            CodecProfileLevel.H263ProfileH320Coding -> "h320 coding"
            CodecProfileLevel.H263ProfileBackwardCompatible -> "backward compatible"
            CodecProfileLevel.H263ProfileISWV2 -> "isw v2"
            CodecProfileLevel.H263ProfileISWV3 -> "isw v3"
            CodecProfileLevel.H263ProfileHighCompression -> "high compression"
            CodecProfileLevel.H263ProfileInternet -> "internet"
            CodecProfileLevel.H263ProfileInterlace -> "interlace"
            CodecProfileLevel.H263ProfileHighLatency -> "high latency"
            else -> null
        }

    private fun getMPEG4Profile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.MPEG4ProfileAdvancedCoding -> "advanced coding profile"
            CodecProfileLevel.MPEG4ProfileAdvancedCore -> "advanced core profile"
            CodecProfileLevel.MPEG4ProfileAdvancedRealTime -> "advanced realtime profile"
            CodecProfileLevel.MPEG4ProfileAdvancedSimple -> "advanced simple profile"
            CodecProfileLevel.MPEG4ProfileBasicAnimated -> "basic animated profile"
            CodecProfileLevel.MPEG4ProfileCore -> "core profile"
            CodecProfileLevel.MPEG4ProfileCoreScalable -> "core scalable profile"
            CodecProfileLevel.MPEG4ProfileHybrid -> "hybrid profile"
            CodecProfileLevel.MPEG4ProfileNbit -> "nbit profile"
            CodecProfileLevel.MPEG4ProfileScalableTexture -> "scalable texture profile"
            CodecProfileLevel.MPEG4ProfileSimple -> "simple profile"
            CodecProfileLevel.MPEG4ProfileSimpleFBA -> "simple fba profile"
            CodecProfileLevel.MPEG4ProfileSimpleFace -> "simple face profile"
            CodecProfileLevel.MPEG4ProfileSimpleScalable -> "simple scalable profile"
            CodecProfileLevel.MPEG4ProfileMain -> "main profile"
            else -> null
        }

    private fun getAVCProfile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.AVCProfileBaseline -> "baseline"
            CodecProfileLevel.AVCProfileMain -> "main"
            CodecProfileLevel.AVCProfileExtended -> "extended"
            CodecProfileLevel.AVCProfileHigh -> "high"
            CodecProfileLevel.AVCProfileHigh10 -> "high 10"
            CodecProfileLevel.AVCProfileHigh422 -> "high 422"
            CodecProfileLevel.AVCProfileHigh444 -> "high 444"
            CodecProfileLevel.AVCProfileConstrainedBaseline -> "constrained baseline"
            CodecProfileLevel.AVCProfileConstrainedHigh -> "constrained high"
            else -> null
        }

    private fun getHEVCProfile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.HEVCProfileMain -> "Main"
            CodecProfileLevel.HEVCProfileMain10 -> "Main 10"
            CodecProfileLevel.HEVCProfileMain10HDR10 -> "Main 10 HDR 10"
            CodecProfileLevel.HEVCProfileMain10HDR10Plus -> "Main 10 HDR 10 Plus"
            CodecProfileLevel.HEVCProfileMainStill -> "Main Still"
            else -> null
        }

    private fun getVP8Profile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.VP8ProfileMain -> "main"
            else -> null
        }

    private fun getVP9Profile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.VP9Profile0 -> "Profile 0"
            CodecProfileLevel.VP9Profile1 -> "Profile 1"
            CodecProfileLevel.VP9Profile2,
            CodecProfileLevel.VP9Profile2HDR -> "Profile 2"
            CodecProfileLevel.VP9Profile3,
            CodecProfileLevel.VP9Profile3HDR -> "Profile 3"
            else -> null
        }

    /**
     * CE (#1029): the AV1 profiles by the decoder's names. The server calls 8-bit and 10-bit AV1
     * both `Main`, so unlike the other codecs these are not the server's names:
     * `JellyfinDeviceProfiles` turns them into the server's profile and a bit depth.
     */
    private fun getAV1Profile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.AV1ProfileMain8 -> "Main 8"
            CodecProfileLevel.AV1ProfileMain10 -> "Main 10"
            CodecProfileLevel.AV1ProfileMain10HDR10 -> "Main 10 HDR10"
            CodecProfileLevel.AV1ProfileMain10HDR10Plus -> "Main 10 HDR10+"
            else -> null
        }

    /**
     * CE (#1061): a decoder's level, numbered the way the server reports a stream's level (FFmpeg's
     * `level`), so the device profile can compare the two. Only H.264, HEVC and AV1 have one: for
     * the other codecs the server has no level, or its numbers run the other way (MPEG-2's 4 is its
     * highest level), and a limit on them would be wrong.
     */
    fun getVideoLevel(codec: String, level: Int): Int? =
        when (codec) {
            "avc",
            "h264" -> getAVCLevel(level)
            "hevc" -> getHEVCLevel(level)
            "av1" -> getAV1Level(level)
            else -> null
        }

    /**
     * CE (#1061): H.264 levels as `level_idc`, ten times the level: 3.0 is 30, 5.1 is 51. Level 1b
     * has no number of its own there and is left out.
     */
    private fun getAVCLevel(level: Int): Int? =
        when (level) {
            CodecProfileLevel.AVCLevel1 -> 10
            CodecProfileLevel.AVCLevel11 -> 11
            CodecProfileLevel.AVCLevel12 -> 12
            CodecProfileLevel.AVCLevel13 -> 13
            CodecProfileLevel.AVCLevel2 -> 20
            CodecProfileLevel.AVCLevel21 -> 21
            CodecProfileLevel.AVCLevel22 -> 22
            CodecProfileLevel.AVCLevel3 -> 30
            CodecProfileLevel.AVCLevel31 -> 31
            CodecProfileLevel.AVCLevel32 -> 32
            CodecProfileLevel.AVCLevel4 -> 40
            CodecProfileLevel.AVCLevel41 -> 41
            CodecProfileLevel.AVCLevel42 -> 42
            CodecProfileLevel.AVCLevel5 -> 50
            CodecProfileLevel.AVCLevel51 -> 51
            CodecProfileLevel.AVCLevel52 -> 52
            CodecProfileLevel.AVCLevel6 -> 60
            CodecProfileLevel.AVCLevel61 -> 61
            CodecProfileLevel.AVCLevel62 -> 62
            else -> null
        }

    /** HEVC levels as `general_level_idc`, 30 times the level: 5.1 is 153. Both tiers count. */
    private fun getHEVCLevel(level: Int): Int? =
        when (level) {
            CodecProfileLevel.HEVCMainTierLevel1,
            CodecProfileLevel.HEVCHighTierLevel1 -> 30
            CodecProfileLevel.HEVCMainTierLevel2,
            CodecProfileLevel.HEVCHighTierLevel2 -> 60
            CodecProfileLevel.HEVCMainTierLevel21,
            CodecProfileLevel.HEVCHighTierLevel21 -> 63
            CodecProfileLevel.HEVCMainTierLevel3,
            CodecProfileLevel.HEVCHighTierLevel3 -> 90
            CodecProfileLevel.HEVCMainTierLevel31,
            CodecProfileLevel.HEVCHighTierLevel31 -> 93
            CodecProfileLevel.HEVCMainTierLevel4,
            CodecProfileLevel.HEVCHighTierLevel4 -> 120
            CodecProfileLevel.HEVCMainTierLevel41,
            CodecProfileLevel.HEVCHighTierLevel41 -> 123
            CodecProfileLevel.HEVCMainTierLevel5,
            CodecProfileLevel.HEVCHighTierLevel5 -> 150
            CodecProfileLevel.HEVCMainTierLevel51,
            CodecProfileLevel.HEVCHighTierLevel51 -> 153
            CodecProfileLevel.HEVCMainTierLevel52,
            CodecProfileLevel.HEVCHighTierLevel52 -> 156
            CodecProfileLevel.HEVCMainTierLevel6,
            CodecProfileLevel.HEVCHighTierLevel6 -> 180
            CodecProfileLevel.HEVCMainTierLevel61,
            CodecProfileLevel.HEVCHighTierLevel61 -> 183
            CodecProfileLevel.HEVCMainTierLevel62,
            CodecProfileLevel.HEVCHighTierLevel62 -> 186
            else -> null
        }

    /**
     * CE (#1029): AV1 levels as `seq_level_idx`, the number the server reports as an AV1 stream's
     * level: 2.0 is 0, 2.1 is 1, and so on to 7.3, which is 23.
     */
    private fun getAV1Level(level: Int): Int? =
        when (level) {
            CodecProfileLevel.AV1Level2 -> 0
            CodecProfileLevel.AV1Level21 -> 1
            CodecProfileLevel.AV1Level22 -> 2
            CodecProfileLevel.AV1Level23 -> 3
            CodecProfileLevel.AV1Level3 -> 4
            CodecProfileLevel.AV1Level31 -> 5
            CodecProfileLevel.AV1Level32 -> 6
            CodecProfileLevel.AV1Level33 -> 7
            CodecProfileLevel.AV1Level4 -> 8
            CodecProfileLevel.AV1Level41 -> 9
            CodecProfileLevel.AV1Level42 -> 10
            CodecProfileLevel.AV1Level43 -> 11
            CodecProfileLevel.AV1Level5 -> 12
            CodecProfileLevel.AV1Level51 -> 13
            CodecProfileLevel.AV1Level52 -> 14
            CodecProfileLevel.AV1Level53 -> 15
            CodecProfileLevel.AV1Level6 -> 16
            CodecProfileLevel.AV1Level61 -> 17
            CodecProfileLevel.AV1Level62 -> 18
            CodecProfileLevel.AV1Level63 -> 19
            CodecProfileLevel.AV1Level7 -> 20
            CodecProfileLevel.AV1Level71 -> 21
            CodecProfileLevel.AV1Level72 -> 22
            CodecProfileLevel.AV1Level73 -> 23
            else -> null
        }

    /** Dolby Vision profile number, as the server reports it in `DvProfile`. */
    fun getDolbyVisionProfile(profile: Int): Int? =
        when (profile) {
            CodecProfileLevel.DolbyVisionProfileDvheStn -> 5
            CodecProfileLevel.DolbyVisionProfileDvheDtb -> 7
            CodecProfileLevel.DolbyVisionProfileDvheSt -> 8
            CodecProfileLevel.DolbyVisionProfileDvav110 -> 10
            else -> null
        }

    fun getDolbyVisionLimit(level: Int): DolbyVisionLimit? =
        when (level) {
            CodecProfileLevel.DolbyVisionLevelHd24 -> DolbyVisionLimit(1280, 720, 24)
            CodecProfileLevel.DolbyVisionLevelHd30 -> DolbyVisionLimit(1280, 720, 30)
            CodecProfileLevel.DolbyVisionLevelFhd24 -> DolbyVisionLimit(1920, 1080, 24)
            CodecProfileLevel.DolbyVisionLevelFhd30 -> DolbyVisionLimit(1920, 1080, 30)
            CodecProfileLevel.DolbyVisionLevelFhd60 -> DolbyVisionLimit(1920, 1080, 60)
            CodecProfileLevel.DolbyVisionLevelUhd24 -> DolbyVisionLimit(3840, 2160, 24)
            CodecProfileLevel.DolbyVisionLevelUhd30 -> DolbyVisionLimit(3840, 2160, 30)
            CodecProfileLevel.DolbyVisionLevelUhd48 -> DolbyVisionLimit(3840, 2160, 48)
            CodecProfileLevel.DolbyVisionLevelUhd60 -> DolbyVisionLimit(3840, 2160, 60)
            CodecProfileLevel.DolbyVisionLevelUhd120 -> DolbyVisionLimit(3840, 2160, 120)
            CodecProfileLevel.DolbyVisionLevel8k30 -> DolbyVisionLimit(7680, 4320, 30)
            CodecProfileLevel.DolbyVisionLevel8k60 -> DolbyVisionLimit(7680, 4320, 60)
            else -> null
        }

    fun getAudioProfile(codec: String, profile: Int): String? =
        when (codec) {
            "aac" -> getAACProfile(profile)
            else -> null
        }

    private fun getAACProfile(profile: Int): String? =
        when (profile) {
            CodecProfileLevel.AACObjectELD -> "ELD"
            CodecProfileLevel.AACObjectHE -> "HE-AAC"
            CodecProfileLevel.AACObjectHE_PS -> "HE-AACv2"
            CodecProfileLevel.AACObjectLC -> "LC"
            CodecProfileLevel.AACObjectLD -> "LD"
            CodecProfileLevel.AACObjectLTP -> "LTP"
            CodecProfileLevel.AACObjectMain -> "Main"
            CodecProfileLevel.AACObjectSSR -> "SSR"
            else -> null
        }
}
