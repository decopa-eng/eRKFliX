package dev.jdtech.jellyfin.core.presentation.household

import android.graphics.Bitmap
import android.graphics.Color
import android.view.KeyEvent
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.jellyfin.application.metadata.port.*
import dev.jdtech.jellyfin.application.metadata.service.LocalMetadataService
import dev.jdtech.jellyfin.application.metadata.service.TmdbSessionController
import dev.jdtech.jellyfin.application.profiles.port.HouseholdProfileStore
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.domain.metadata.model.*
import dev.jdtech.jellyfin.domain.metadata.port.MetadataCatalog
import dev.jdtech.jellyfin.domain.profiles.model.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only synthetic adapters. Never contacts TMDB or enables production admission. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class TmdbSharedUiInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private class Fixture(ready: Boolean = false) {
        var household = HouseholdProfiles()
        var token: String? = null
        var corrupt = true
        var resets = 0
        var requests = 0
        var artworkRequests = 0
        var binding: MetadataId? = null
        val profiles = HouseholdProfileService(object : HouseholdProfileStore {
            override suspend fun read() = household
            override suspend fun update(transform: (HouseholdProfiles) -> HouseholdProfiles): HouseholdProfiles {
                household = transform(household)
                return household
            }
        }, newId = { "fixture" })
        val record = LocalMetadataScope("fixture", HouseholdMediaKey("local-document", "a".repeat(64)))
        val series = MetadataMatch(MetadataId(MetadataKind.TV, 44), "Sentetik Dizi", null, 2020,
            "https://image.tmdb.org/t/p/w500/synthetic.jpg")
        val service = LocalMetadataService(profiles, object : LocalMetadataBindings {
            override suspend fun find(scope: LocalMetadataScope) = binding
            override suspend fun replace(scope: LocalMetadataScope, expected: MetadataId?, chosen: MetadataId?) {
                check(scope == record && binding == expected)
                binding = chosen
            }
            override suspend fun removeProfile(profileId: String) = Unit
        }, object : MetadataCatalog {
            override suspend fun search(title: String, kind: MetadataKind, year: Int?): List<MetadataMatch> {
                requests++
                check(title == "Sentetik Dizi" && kind == MetadataKind.TV)
                return listOf(series)
            }
            override suspend fun details(id: MetadataId): MetadataDetails {
                requests++
                check(id == series.id)
                return MetadataDetails(series, "Sentetik bölüm açıklaması",
                    "https://image.tmdb.org/t/p/w1280/synthetic.jpg", 8.0,
                    listOf("Macera"), listOf("Sentetik Oyuncu"), listOf("Sentetik Yönetmen"),
                    listOf(MetadataMatch(MetadataId(MetadataKind.TV, 45), "Sentetik Öneri", null, 2021, null)),
                    listOf(MetadataSeason(1, "Sentetik Sezon", null)))
            }
            override suspend fun episodes(series: MetadataId, season: Int): List<MetadataEpisode> {
                requests++
                check(series == this@Fixture.series.id && season == 1)
                return listOf(MetadataEpisode(1, "Sentetik Bölüm", "Bölüm test açıklaması", null))
            }
        })
        val session = TmdbSessionController(service, object : TmdbCredentialStore {
            override suspend fun read() = token
            override suspend fun provision(token: String) { this@Fixture.token = token }
            override suspend fun revoke() { token = null }
        }, object : TmdbSessionResources {
            override fun invalidateMetadata() = Unit
            override fun enableArtwork() = Unit
            override suspend fun disableArtwork() = Unit
        }, { ready }, object : LocalMetadataBindingRecovery {
            override suspend fun status() = if (corrupt) LocalMetadataBindingRecovery.Status.CORRUPT
                else LocalMetadataBindingRecovery.Status.HEALTHY
            override suspend fun resetCorrupt(): Boolean {
                if (!corrupt) return false
                corrupt = false
                resets++
                return true
            }
        })
        val access = TmdbUiAccess(session, service) { url ->
            artworkRequests++
            val wide = url.contains("w1280")
            Bitmap.createBitmap(if (wide) 320 else 160, if (wide) 180 else 240, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(if (wide) Color.rgb(40, 70, 100) else Color.rgb(100, 70, 40)) }
        }
        suspend fun init() {
            profiles.create("Test profili")
            profiles.recordPlayback("fixture", record.media, 120, false)
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            val folder = File(instrumentation.targetContext.filesDir, "tmdb-ui").apply { mkdirs() }
            File(folder, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { bitmap.recycle() }
    }

    private fun waitText(value: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun closedGateDpadSettingsCannotExposeToken(): Unit {
        val f = Fixture()
        runBlocking { f.init() }
        compose.setContent {
            ErkHouseholdTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        TmdbSettingsPanel(f.access, enabled = true, profileId = "fixture")
                    }
                }
            }
        }
        val action = compose.onNodeWithText("TMDB ayarları ve kaynak bildirimi")
        action.performSemanticsAction(SemanticsActions.RequestFocus)
        action.assertIsFocused()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        waitText("TMDB erişimi kapalı")
        compose.onNodeWithText("API Read Access Token").assertDoesNotExist()
        compose.onNodeWithText("TMDB erişimine izin ver").assertDoesNotExist()
        screenshot("closed-settings")
        assertEquals(0, f.requests)
        assertNull(f.token)
    }

    @Test fun closedGateTouchSettingsCannotExposeToken(): Unit {
        val f = Fixture()
        runBlocking { f.init() }
        compose.setContent {
            ErkHouseholdTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        TmdbSettingsPanel(f.access, enabled = true, profileId = "fixture")
                    }
                }
            }
        }
        compose.onNodeWithText("TMDB ayarları ve kaynak bildirimi").performTouchInput { click() }
        waitText("TMDB erişimi kapalı")
        compose.onNodeWithText("API Read Access Token").assertDoesNotExist()
        compose.onNodeWithText("TMDB erişimine izin ver").assertDoesNotExist()
        screenshot("closed-settings")
        assertEquals(0, f.requests)
        assertNull(f.token)
    }

    private fun waitForImeHidden(stage: String) {
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info
        try {
            compose.waitUntil(10_000) {
                val windows = automation.windows
                windows.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } &&
                    windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            }
        } catch (failure: Throwable) {
            // Preserve the strict oracle; collect evidence even on timeout.
            android.util.Log.e("ErkvisionTmdbFixture", "IME not hidden at " + stage + "; windows=" +
                automation.windows.joinToString { window ->
                    val bounds = android.graphics.Rect()
                    window.getBoundsInScreen(bounds)
                    "type=" + window.type + ",bounds=" + bounds + ",active=" + window.isActive
                })
            runCatching { screenshot("ime-timeout-" + stage) }
            throw failure
        }
    }

    @Test fun recoveryRequiresConfirmationAndPreservesHousehold(): Unit {
        val f = Fixture()
        runBlocking { f.init() }
        val before = f.household
        compose.setContent {
            ErkHouseholdTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        TmdbRecoveryPanel(f.access, "fixture", enabled = true)
                    }
                }
            }
        }
        val inspect = compose.onNodeWithText("TMDB eşleştirme dosyasını denetle")
        inspect.performClick()
        waitText("Bozuk TMDB eşleştirme dosyası")
        screenshot("recovery-confirmation")
        compose.onNodeWithText("İptal").performClick()
        compose.waitForIdle()
        assertEquals(0, f.resets)
        inspect.performClick()
        waitText("Bozuk TMDB eşleştirme dosyası")
        compose.onNodeWithText("Bozuk dosyayı sıfırla").performClick()
        waitText("Bozuk eşleştirme dosyası sıfırlandı. TMDB erişimi kapalıdır.")
        assertEquals(1, f.resets)
        assertEquals(before, f.household)
        assertEquals(0, f.requests)
    }

    @Test fun pickerFailureRevealedWithoutMovingDpadFocus(): Unit {
        val shown = mutableStateOf(false)
        val activations = java.util.concurrent.atomic.AtomicInteger(0)
        val actionText = "Synthetic ZIP action"
        val errorText = "Cihazda uygun dosya seçici yok veya dosyaya erişilemiyor."
        compose.setContent {
            ErkHouseholdTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Spacer(Modifier.height(1200.dp))
                        Button(
                            onClick = { activations.incrementAndGet(); shown.value = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(actionText) }
                        if (shown.value) HouseholdPickerError(reveal = true)
                        Spacer(Modifier.height(600.dp))
                    }
                }
            }
        }
        val action = compose.onNodeWithText(actionText)
        action.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        action.assertIsFocused()
        compose.onNodeWithText(errorText).assertDoesNotExist()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        waitText(errorText)
        compose.waitForIdle()
        compose.onNodeWithText(errorText).assertIsDisplayed()
        action.assertIsFocused()
        assertEquals(1, activations.get())
        screenshot("picker-error-visible")
    }

    @Test fun explicitSearchArtworkEpisodesAndBinding(): Unit {
        val f = Fixture(ready = true)
        runBlocking { f.init(); f.session.activate("synthetic-test-only") }
        val before = f.household
        val open = mutableStateOf(true)
        compose.setContent {
            ErkHouseholdTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (open.value) TmdbSelectionDialog(f.access, f.record) { open.value = false }
                }
            }
        }
        val field = compose.onNode(hasSetTextAction() and hasText("Film / dizi adı"))
        field.performScrollTo().performTextInput("Sentetik Dizi")
        compose.onNodeWithText("Dizi").performScrollTo().performClick()
        compose.onNodeWithText("TMDB’de ara").performScrollTo().performClick()
        waitText("Sentetik Dizi · 2020")
        waitForImeHidden("search")
        if (instrumentation.targetContext.packageManager.hasSystemFeature("android.software.leanback")) {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Sentetik Dizi · 2020") and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.onNodeWithText("Sentetik Dizi · 2020").performScrollTo().performClick()
        waitText("Arka plan görselini göster")
        compose.onNodeWithText("Arka plan görselini göster").performScrollTo().performClick()
        waitText("Afişi göster")
        compose.onNodeWithText("Afişi göster").performScrollTo()
        waitForImeHidden("backdrop")
        screenshot("detail-backdrop")
        compose.onNodeWithText("Sentetik Sezon").performScrollTo().performClick()
        waitText("Bölüm 1 · Sentetik Bölüm")
        compose.onNodeWithText("Bölüm 1 · Sentetik Bölüm").performScrollTo().assertIsDisplayed()
        waitForImeHidden("episodes")
        screenshot("detail-episodes")
        compose.onNodeWithText("Sentetik Öneri · 2021").performScrollTo().assertIsDisplayed()
        assertNull(f.binding)
        compose.onNodeWithText("Bu eşleştirmeyi onayla").performClick()
        compose.waitForIdle()
        assertFalse(open.value)
        assertEquals(f.series.id, f.binding)
        assertEquals(before, f.household)
        assertEquals(3, f.requests)
        assertEquals(2, f.artworkRequests)
    }
}
