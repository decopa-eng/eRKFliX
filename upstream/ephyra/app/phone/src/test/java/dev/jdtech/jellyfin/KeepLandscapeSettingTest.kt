package dev.jdtech.jellyfin

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import dev.jdtech.jellyfin.settings.R as SettingsR
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.settings.presentation.enums.AppVariant
import dev.jdtech.jellyfin.settings.presentation.settings.PlayerSettingsViewModel
import dev.jdtech.jellyfin.settings.presentation.settings.SettingsTree
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

/** CE (#363): "Keep the player in landscape" shows only where the player can get a wide window. */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class KeepLandscapeSettingTest {

    private lateinit var context: Context
    private lateinit var appPreferences: AppPreferences

    @BeforeEach
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val sp = context.getSharedPreferences("keep_landscape_test", Context.MODE_PRIVATE)
        appPreferences = AppPreferences(sp)
    }

    private fun shown(variant: AppVariant = AppVariant.PHONE): Boolean {
        val viewModel = PlayerSettingsViewModel(context, SettingsTree(appPreferences, variant))
        viewModel.loadPreferences()
        return viewModel.state.value.preferenceGroups
            .flatMap { it.preferences }
            .any { it.nameStringResource == SettingsR.string.ce_pref_player_keep_landscape }
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `hidden on a phone`() {
        assertFalse(shown())
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun `hidden on a phone held in landscape`() {
        assertFalse(shown())
    }

    @Test
    @Config(qualifiers = "w1024dp-h640dp")
    fun `shown on a tablet`() {
        assertTrue(shown())
    }

    @Test
    @Config(qualifiers = "w640dp-h1024dp")
    fun `shown on a tablet held upright`() {
        assertTrue(shown())
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `shown on a folded foldable, which has a hinge sensor`() {
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE, true)
        assertTrue(shown())
    }

    @Test
    @Config(qualifiers = "w1024dp-h640dp")
    fun `never on TV`() {
        assertFalse(shown(AppVariant.TV))
    }

    @Test
    fun `off by default`() {
        assertFalse(appPreferences.getValue(appPreferences.playerKeepLandscape))
    }

    // #917: whether the system honours the request is a per-display setting, not the version.
    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h640dp")
    fun `shown on an Android 16 tablet`() {
        assertTrue(shown())
    }

    @Test
    @Config(sdk = [37], qualifiers = "w640dp-h1024dp")
    fun `shown on an Android 17 tablet held upright`() {
        assertTrue(shown())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `hidden on an Android 16 phone`() {
        assertFalse(shown())
    }
}
