package dev.jdtech.jellyfin.domain.playback.rule

import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting

/**
 * Whether the player moves on to the next item by itself when an item ends.
 *
 * Pure: the caller reads the setting and the server value, so this can be tested without Android or
 * a server.
 *
 * @param setting the "Play next episode automatically" setting. [AutoPlayNextSetting.ON] and
 *   [AutoPlayNextSetting.OFF] override the server; [AutoPlayNextSetting.SERVER] follows [server].
 * @param server the Jellyfin user's `enableNextEpisodeAutoPlay`, or `null` when it is not known
 *   (offline, or the request failed). Unknown falls back to autoplay, the behaviour before the
 *   setting existed.
 */
fun resolveAutoPlayNext(setting: AutoPlayNextSetting, server: Boolean?): Boolean =
    when (setting) {
        AutoPlayNextSetting.ON -> true
        AutoPlayNextSetting.OFF -> false
        AutoPlayNextSetting.SERVER -> server ?: true
    }

/**
 * True if [resolveAutoPlayNext] needs the server value for [setting], i.e. it is not overridden.
 */
fun autoPlayNextFollowsServer(setting: AutoPlayNextSetting): Boolean =
    setting == AutoPlayNextSetting.SERVER
