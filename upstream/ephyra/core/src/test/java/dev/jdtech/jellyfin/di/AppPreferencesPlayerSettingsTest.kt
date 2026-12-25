package dev.jdtech.jellyfin.di

import android.app.Application
import android.content.Context
import dev.jdtech.jellyfin.domain.playback.model.QualityNetwork
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * #970 (step 15): the preference behind each setting `ResolvePlayback` reads and writes through
 * [AppPreferencesPlayerSettings], by key, as it read them itself before it moved to `application`.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class AppPreferencesPlayerSettingsTest {
    private val stored =
        RuntimeEnvironment.getApplication().getSharedPreferences("player", Context.MODE_PRIVATE)
    private val settings = AppPreferencesPlayerSettings(AppPreferences(stored))

    @Test
    fun `the defaults are ExoPlayer, Dolby Vision direct play, the original and no language`() {
        assertEquals("exoplayer", settings.backend)
        assertEquals(true, settings.directPlayDolbyVision)
        assertEquals(0, settings.maxBitrate(QualityNetwork.WIFI))
        assertEquals(0, settings.maxBitrate(QualityNetwork.MOBILE))
        assertNull(settings.preferredAudioLanguage)
    }

    @Test
    fun `each setting reads its preference`() {
        stored
            .edit()
            .putString("pref_player_backend", "mpv")
            .putBoolean("pref_player_direct_play_dovi", false)
            .putInt("pref_player_max_bitrate", 8_000_000)
            .putInt("pref_player_max_bitrate_mobile", 720_000)
            .putString("pref_audio_language", "nld")
            .commit()

        assertEquals("mpv", settings.backend)
        assertEquals(false, settings.directPlayDolbyVision)
        assertEquals(8_000_000, settings.maxBitrate(QualityNetwork.WIFI))
        assertEquals(720_000, settings.maxBitrate(QualityNetwork.MOBILE))
        assertEquals("nld", settings.preferredAudioLanguage)
    }

    @Test
    fun `a cap is stored in the preference of its network only`() {
        settings.setMaxBitrate(QualityNetwork.MOBILE, 720_000)

        assertEquals(720_000, stored.getInt("pref_player_max_bitrate_mobile", -1))
        assertEquals(false, stored.contains("pref_player_max_bitrate"))

        settings.setMaxBitrate(QualityNetwork.WIFI, 4_000_000)

        assertEquals(4_000_000, stored.getInt("pref_player_max_bitrate", -1))
        assertEquals(720_000, stored.getInt("pref_player_max_bitrate_mobile", -1))
    }

    @Test
    fun `resolution matching defaults off and is independent of cadence`() {
        assertEquals(false,settings.matchDisplayResolution)
        assertEquals(false,settings.matchRefreshRate)
        stored.edit().putBoolean("pref_player_tv_match_display_resolution",true).commit()
        assertEquals(true,settings.matchDisplayResolution)
        assertEquals(false,settings.matchRefreshRate)
        stored.edit().putBoolean("pref_player_tv_match_display_resolution",false)
            .putBoolean("pref_player_tv_match_refresh_rate",true).commit()
        assertEquals(false,settings.matchDisplayResolution)
        assertEquals(true,settings.matchRefreshRate)
    }
}
