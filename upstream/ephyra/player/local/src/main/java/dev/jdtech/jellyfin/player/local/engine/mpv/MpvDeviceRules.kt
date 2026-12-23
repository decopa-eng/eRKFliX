package dev.jdtech.jellyfin.player.local.engine.mpv

/**
 * CE (#1073): mpv settings that are known to be broken on some devices, and what plays instead.
 *
 * Plain Kotlin: the caller reads the device ([MpvEngine] reads `Build.MANUFACTURER` and
 * `Build.MODEL`), so the rules are tested without Android. A new rule is one more entry in
 * [hwdecRules]; a rule about another option gets its own list and function here.
 */
internal object MpvDeviceRules {

    /**
     * On the devices of [manufacturer] with one of [models], the hardware decoding mode [broken] is
     * replaced by [working]. Every string is compared without case.
     */
    data class HwdecRule(
        val manufacturer: String,
        val models: Set<String>,
        val broken: String,
        val working: String,
    ) {
        fun appliesTo(hwdec: String, manufacturer: String, model: String): Boolean =
            broken.equals(hwdec.trim(), ignoreCase = true) &&
                this.manufacturer.equals(manufacturer.trim(), ignoreCase = true) &&
                models.any { it.equals(model.trim(), ignoreCase = true) }
    }

    /**
     * The Pixel 11 family freezes for good when the subtitle track is switched while mpv decodes
     * with `hwdec=mediacodec`: the Tensor codec never returns from `dequeueOutputBuffer` while
     * mpv's zero-copy path holds its output buffers across the demuxer's refresh seek. With
     * `mediacodec-copy` the decoded frames are copied out of the codec's buffers, so mpv does not
     * hold them and the codec is not left waiting.
     *
     * From Findroid 20bf6f536 ("fix(mpv): work around a Pixel 11 zero-copy decoding freeze"), which
     * confirmed it on a Pixel 11 Pro with the Android 17 DP11 beta and expects the whole family to
     * behave the same (one Tensor G6 codec stack). Not reproduced here: nobody on Ephyra has the
     * device. Test again on stable Android 17 and remove the rule when the freeze is gone.
     */
    val PIXEL_11_COPY_DECODING =
        HwdecRule(
            manufacturer = "Google",
            models = setOf("Pixel 11", "Pixel 11 Pro", "Pixel 11 Pro XL", "Pixel 11 Pro Fold"),
            broken = "mediacodec",
            working = "mediacodec-copy",
        )

    val hwdecRules = listOf(PIXEL_11_COPY_DECODING)

    /**
     * The hardware decoding mode mpv gets on this device: [hwdec] (the setting) unless a rule
     * replaces it. The first rule that applies wins.
     */
    fun hwdec(hwdec: String, manufacturer: String, model: String): String =
        hwdecRules.firstOrNull { it.appliesTo(hwdec, manufacturer, model) }?.working ?: hwdec
}
