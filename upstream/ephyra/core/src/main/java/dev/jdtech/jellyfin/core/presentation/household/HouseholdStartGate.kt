package dev.jdtech.jellyfin.core.presentation.household

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.jdtech.jellyfin.application.profiles.service.HouseholdForegroundSync
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.application.device.port.RuntimePermissions
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery
import androidx.media3.common.Player
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The household hub does not construct a fake media-server session.
 * Existing server navigation (including its PIN gate) remains intact.
 */
@Composable
fun HouseholdStartGate(
    service: HouseholdProfileService,
    serverReady: Boolean,
    createLocalPlayer: (CoroutineScope, () -> Long, () -> Long) -> Player,
    importLocalSubtitle: suspend (Uri, File, Boolean) -> ExternalSubtitle?,
    pairingControls: dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls? = null,
    qrScanner: (@Composable (Boolean, (String)->Unit)->Unit)? = null,
    peerDiscovery: HouseholdPeerDiscovery? = null,
    analyzeLocalSubtitle: AnalyzeLocalSubtitle? = null,
    translateLocalSubtitle: TranslateLocalSubtitle? = null,
    correctLocalSubtitleDrift: CorrectLocalSubtitleDrift? = null,
    openExistingServer: Boolean = false,
    localPipEnabled: Boolean = false,
    voiceSearchPermissions: RuntimePermissions? = null,
    prepareLocalZipSubtitle: PrepareLocalZipSubtitle? = null,
    metadataUi: TmdbUiAccess? = null,
    bindLocalDisplay: ((Player, Lifecycle) -> AutoCloseable)? = null,
    createLocalPlayerWithAudio: ((CoroutineScope, () -> Long, () -> Long, LocalAudioChoice) -> LocalAudioPreviewSession)? = null,
    serverContent: @Composable () -> Unit,
) {
    var serverMode by rememberSaveable { mutableStateOf(openExistingServer && serverReady) }
    var selection by remember { mutableStateOf<LocalDocumentSelection?>(null) }
    var requestedProfile by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val zipRoute = prepareLocalZipSubtitle?.takeIf { (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
    val audioRoute = createLocalPlayerWithAudio?.takeIf { (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
    var requestedAudioMode by rememberSaveable { mutableStateOf<String?>(null) }
    val pickerScope = rememberCoroutineScope()
    var checkingAudioResult by remember { mutableStateOf(false) }
    val resolver = context.contentResolver
    val access = remember(resolver) { LocalDocumentAccess(resolver) }
    var pickerError by remember { mutableStateOf(false) }
    var wantsSubtitle by rememberSaveable { mutableStateOf(false) }
    var preferTurkishLegacy by rememberSaveable { mutableStateOf(false) }
    var wantsZip by rememberSaveable { mutableStateOf(false) }
    var subtitleProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var subtitleVideo by rememberSaveable { mutableStateOf<String?>(null) }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val profileId = subtitleProfile
        val video = subtitleVideo?.let(Uri::parse)
        val legacy = preferTurkishLegacy
        val zip = wantsZip
        wantsZip = false
        preferTurkishLegacy = false
        subtitleProfile = null
        subtitleVideo = null
        if (profileId != null && video?.scheme == "content") {
            if (zip && zipRoute == null) pickerError = true
            else if (uri == null || uri.scheme == "content") {
                selection = LocalDocumentSelection(profileId, video, uri, preferTurkishLegacy = uri != null && legacy && !zip, archiveZip = uri != null && zip)
            } else pickerError = true
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val profileId = requestedProfile
        val withSubtitle = wantsSubtitle
        val requestedAudio = requestedAudioMode
        requestedAudioMode = null
        requestedProfile = null
        wantsSubtitle = false
        if (uri == null || profileId == null || uri.scheme != "content" || !withSubtitle) {
            preferTurkishLegacy = false
            wantsZip = false
        }
        if (uri != null && profileId != null) {
            if (uri.scheme != "content") pickerError = true
            else if (!withSubtitle) {
                try {
                    val choice = localAudioChoiceForResult(requestedAudio, audioRoute != null, false)
                    if (choice == null) {
                        selection = LocalDocumentSelection(profileId, uri)
                    } else {
                        checkingAudioResult = true
                        pickerScope.launch {
                            try {
                                val snapshot = service.snapshot()
                                val profile = snapshot.profiles.singleOrNull { it.id == profileId }
                                if (localAudioResultAllowed(profileId, snapshot.activeId,
                                        profile?.let(service::isAccessible) == true,
                                        !serverMode && selection == null && audioRoute != null)) {
                                    selection = LocalDocumentSelection(profileId, uri, audioChoice = choice)
                                } else pickerError = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                pickerError = true
                            } finally {
                                checkingAudioResult = false
                            }
                        }
                    }
                } catch (_: IllegalArgumentException) {
                    pickerError = true
                }
            }
            else if (requestedAudio != null) pickerError = true
            else {
                subtitleProfile = profileId
                subtitleVideo = uri.toString()
                try {
                    subtitlePicker.launch(if (wantsZip) arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream") else arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    subtitleProfile = null
                    subtitleVideo = null
                    wantsZip = false
                    preferTurkishLegacy = false
                    pickerError = true
                } catch (_: SecurityException) {
                    subtitleProfile = null
                    subtitleVideo = null
                    wantsZip = false
                    preferTurkishLegacy = false
                    pickerError = true
                }
            }
        }
    }
    fun pickVideo(profileId: String, withSubtitle: Boolean, legacy: Boolean = false, zip: Boolean = false, audioChoice: LocalAudioChoice? = null) {
        // Never overwrite an in-flight document contract's owner or audio intent.
        if (!localPickerMayStart(requestedProfile, subtitleProfile, checkingAudioResult)) return
        requestedAudioMode = null
        if (audioChoice != null && (audioRoute == null || withSubtitle || zip)) return
        if (zip && zipRoute == null) return
        if (zip || audioChoice != null) {
            // Resolve the exact AndroidX contract, including its MIME extras.
            // A known framework stub is not a usable system document picker.
            val contract = ActivityResultContracts.OpenDocument()
            val videoHandler = context.packageManager.resolveActivity(
                contract.createIntent(context, arrayOf("video/*")), PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo
            val zipHandler = if (zip) context.packageManager.resolveActivity(
                contract.createIntent(context, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")),
                PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo else null
            if (!localPreviewDocumentHandlersAvailable(
                    videoHandler?.packageName, videoHandler?.name, zip,
                    zipHandler?.packageName, zipHandler?.name)) {
                requestedProfile = null
                requestedAudioMode = null
                wantsSubtitle = false
                wantsZip = false
                preferTurkishLegacy = false
                subtitleProfile = null
                subtitleVideo = null
                pickerError = true
                return
            }
        }
        wantsZip = withSubtitle && zip
        requestedProfile = profileId
        requestedAudioMode = audioChoice?.name
        wantsSubtitle = withSubtitle
        preferTurkishLegacy = withSubtitle && legacy
        pickerError = false
        try {
            picker.launch(arrayOf("video/*"))
        } catch (_: ActivityNotFoundException) {
            requestedProfile = null
            requestedAudioMode = null
            wantsSubtitle = false
            wantsZip = false
            preferTurkishLegacy = false
            pickerError = true
        } catch (_: SecurityException) {
            requestedProfile = null
            requestedAudioMode = null
            wantsSubtitle = false
            wantsZip = false
            preferTurkishLegacy = false
            pickerError = true
        }
    }
    // One foreground owner for automatic and explicit discovery; suspend before manual operations.
    var manualPairingOpen by remember { mutableStateOf(false) }
    var syncRefreshGeneration by remember { mutableStateOf(0L) }
    val discoveryMutex = remember { Mutex() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (pairingControls != null && peerDiscovery != null) {
        val enabled by peerDiscovery.automaticEnabled.collectAsState()
        LaunchedEffect(pairingControls, peerDiscovery, enabled, manualPairingOpen, lifecycle) {
            if (enabled && !manualPairingOpen) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                discoveryMutex.withLock {
                    HouseholdForegroundSync(pairingControls, peerDiscovery).runForeground {
                        if (it.received > 0) syncRefreshGeneration++
                    }
                }
            }
        }
    }
    val local = selection
    if (local != null) {
        ErkHouseholdTheme {
            Surface(Modifier.fillMaxSize()) {
                val audioFactory: ((CoroutineScope, () -> Long, () -> Long) -> LocalAudioPreviewSession)? =
                    local.audioChoice?.let { choice ->
                        { scope, delay, duration -> requireNotNull(audioRoute)(scope, delay, duration, choice) }
                    }
                LocalDocumentPlayback(local, service, createLocalPlayer, importLocalSubtitle, localPipEnabled, analyzeLocalSubtitle, translateLocalSubtitle, correctLocalSubtitleDrift, prepareLocalZipSubtitle = zipRoute, bindDisplay = bindLocalDisplay, createAudioPreviewSession = audioFactory) { selection = null }
            }
        }
    } else if (!serverMode) {
        ErkHouseholdTheme {
            HouseholdHome(
                service = service,
                metadataUi = metadataUi,
                pairingControls = pairingControls,
                qrScanner = qrScanner,
                peerDiscovery = peerDiscovery,
                discoveryMutex = discoveryMutex,
                onManualPairingOpen = { manualPairingOpen = it },
                syncRefreshGeneration = syncRefreshGeneration,
                onOpenServer = {
                    if (localPickerMayStart(requestedProfile, subtitleProfile, checkingAudioResult)) serverMode = true
                },
                pickerError = pickerError,
                documentAccess = access,
                voiceSearchPermissions = voiceSearchPermissions,
                onReopenLocalFile = { record ->
                    if (localPickerMayStart(requestedProfile, subtitleProfile, checkingAudioResult)) {
                        val uri = runCatching { access.find(record.media) }.getOrNull()
                        if (record.reopenAllowed && uri != null) {
                            pickerError = false
                            selection = LocalDocumentSelection(record.profileId, uri)
                        } else {
                            pickerError = true
                        }
                    }
                },
                onOpenLocalFile = { pickVideo(it, false) },
                onOpenLocalWithAudio = audioRoute?.let { { profileId: String, choice: LocalAudioChoice -> pickVideo(profileId, false, audioChoice = choice) } },
                onOpenLocalWithSubtitle = { profileId, legacy -> pickVideo(profileId, true, legacy) },
                onOpenLocalWithZip = zipRoute?.let { { profileId: String -> pickVideo(profileId, true, zip = true) } },
            )
        }
    } else if (serverReady) {
        serverContent()
    } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Button(
                onClick = { serverMode = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.erk_household_return))
            }
            Box(Modifier.weight(1f)) { serverContent() }
        }
    }
}
