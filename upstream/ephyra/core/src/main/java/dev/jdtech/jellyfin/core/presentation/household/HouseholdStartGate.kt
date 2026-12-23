package dev.jdtech.jellyfin.core.presentation.household

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import androidx.media3.common.Player
import dev.jdtech.jellyfin.core.R
import kotlinx.coroutines.CoroutineScope

/**
 * The household hub does not construct a fake media-server session.
 * Existing server navigation (including its PIN gate) remains intact.
 */
@Composable
fun HouseholdStartGate(
    service: HouseholdProfileService,
    serverReady: Boolean,
    createLocalPlayer: (CoroutineScope) -> Player,
    openExistingServer: Boolean = false,
    serverContent: @Composable () -> Unit,
) {
    var serverMode by rememberSaveable { mutableStateOf(openExistingServer && serverReady) }
    var selection by remember { mutableStateOf<LocalDocumentSelection?>(null) }
    var requestedProfile by rememberSaveable { mutableStateOf<String?>(null) }
    val resolver = LocalContext.current.contentResolver
    val access = remember(resolver) { LocalDocumentAccess(resolver) }
    var pickerError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val profileId = requestedProfile
        requestedProfile = null
        if (uri != null && profileId != null) {
            if (uri.scheme == "content") selection = LocalDocumentSelection(profileId, uri)
            else pickerError = true
        }
    }
    val local = selection
    if (local != null) {
        LocalDocumentPlayback(local, service, createLocalPlayer) { selection = null }
    } else if (!serverMode) {
        HouseholdHome(
            service = service,
            onOpenServer = { serverMode = true },
            pickerError = pickerError,
            documentAccess = access,
            onReopenLocalFile = { record ->
                val uri = runCatching { access.find(record.media) }.getOrNull()
                if (record.reopenAllowed && uri != null) {
                    pickerError = false
                    selection = LocalDocumentSelection(record.profileId, uri)
                } else {
                    pickerError = true
                }
            },
            onOpenLocalFile = { profileId ->
                requestedProfile = profileId
                pickerError = false
                try {
                    picker.launch(arrayOf("video/*"))
                } catch (_: ActivityNotFoundException) {
                    requestedProfile = null
                    pickerError = true
                } catch (_: SecurityException) {
                    requestedProfile = null
                    pickerError = true
                }
            },
        )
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
