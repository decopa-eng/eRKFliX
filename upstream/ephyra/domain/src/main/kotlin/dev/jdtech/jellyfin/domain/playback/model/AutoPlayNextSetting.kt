package dev.jdtech.jellyfin.domain.playback.model

/** The "Play next episode automatically" setting. */
enum class AutoPlayNextSetting {
    /** Follow the Jellyfin user's `enableNextEpisodeAutoPlay`. Also an unset or unknown value. */
    SERVER,

    /** Always move on to the next item, whatever the server says. */
    ON,

    /** Never move on by itself, whatever the server says. */
    OFF,
}
