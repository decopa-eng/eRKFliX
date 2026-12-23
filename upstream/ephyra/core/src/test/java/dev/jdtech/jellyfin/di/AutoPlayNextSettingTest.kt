package dev.jdtech.jellyfin.di

import dev.jdtech.jellyfin.domain.playback.model.AutoPlayNextSetting
import dev.jdtech.jellyfin.settings.domain.Constants
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

/** #970: the stored "Play next episode automatically" value as [AutoPlayNextSetting]. */
class AutoPlayNextSettingTest {

    @Test
    fun `the stored values map to their setting`() {
        assertEquals(AutoPlayNextSetting.ON, autoPlayNextSetting(Constants.PlayerAutoPlayNext.ON))
        assertEquals(AutoPlayNextSetting.OFF, autoPlayNextSetting(Constants.PlayerAutoPlayNext.OFF))
        assertEquals(
            AutoPlayNextSetting.SERVER,
            autoPlayNextSetting(Constants.PlayerAutoPlayNext.SERVER),
        )
    }

    @Test
    fun `an unset value follows the server`() {
        assertEquals(AutoPlayNextSetting.SERVER, autoPlayNextSetting(null))
    }

    @Test
    fun `an unknown value follows the server`() {
        assertEquals(AutoPlayNextSetting.SERVER, autoPlayNextSetting("garbage"))
    }
}
