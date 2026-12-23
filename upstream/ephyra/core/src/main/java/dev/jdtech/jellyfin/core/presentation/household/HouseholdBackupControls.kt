package dev.jdtech.jellyfin.core.presentation.household

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdBackup
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun readBackup(input: InputStream): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) throw IllegalStateException("Backup input made no progress")
        require(out.size() <= HouseholdBackup.MAX_BYTES - count) { "Backup too large" }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

@Composable
internal fun HouseholdBackupControls(
    service: HouseholdProfileService,
    state: HouseholdProfiles,
    busy: Boolean,
    execute: (suspend () -> HouseholdProfiles) -> Unit,
) {
    val resolver = LocalContext.current.contentResolver
    var confirmExport by remember { mutableStateOf(false) }
    var pickerFailed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = null
        execute {
            require(uri.scheme == "content")
            val bytes = withContext(Dispatchers.IO) { service.exportBackup() }
            withContext(Dispatchers.IO) {
                requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            val current = service.snapshot()
            status = R.string.erk_backup_exported
            current
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = null
        execute {
            require(uri.scheme == "content")
            val bytes = withContext(Dispatchers.IO) {
                requireNotNull(resolver.openInputStream(uri)).use(::readBackup)
            }
            val restored = withContext(Dispatchers.IO) { service.restoreEmptyHousehold(bytes) }
            status = R.string.erk_backup_restored
            restored
        }
    }
    fun launchPicker(action: () -> Unit) {
        pickerFailed = false
        status = null
        try { action() } catch (_: android.content.ActivityNotFoundException) {
            pickerFailed = true
        } catch (_: SecurityException) {
            pickerFailed = true
        }
    }

    val protected = state.profiles.any { it.pin != null }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = !busy && state.profiles.isNotEmpty() && !protected, onClick = { confirmExport = true }) {
            Text(stringResource(R.string.erk_backup_export))
        }
        TextButton(enabled = !busy && state.profiles.isEmpty(), onClick = {
            launchPicker { restore.launch(arrayOf("application/json", "text/plain")) }
        }) { Text(stringResource(R.string.erk_backup_restore)) }
    }
    Text(stringResource(R.string.erk_backup_limit), style = MaterialTheme.typography.bodySmall)
    if (protected) Text(stringResource(R.string.erk_pin_backup_blocked), style = MaterialTheme.typography.bodySmall)
    if (pickerFailed) Text(stringResource(R.string.erk_local_picker_error), color = MaterialTheme.colorScheme.error)
    status?.let { Text(stringResource(it), Modifier.padding(vertical = 4.dp)) }
    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text(stringResource(R.string.erk_backup_export)) },
            text = { Text(stringResource(R.string.erk_backup_privacy)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmExport = false
                    launchPicker { export.launch("erkvision-household.json") }
                }) { Text(stringResource(R.string.erk_backup_export)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) { Text(stringResource(R.string.erk_household_cancel)) }
            },
        )
    }
}
