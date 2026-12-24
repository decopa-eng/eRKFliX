package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R

/**
 * Reference profile for the owner's Denon AVR-X2400H and XGIMI H2.
 * It documents device limits only; it never changes routes, output formats,
 * refresh rates, HDR settings, power, volume or network control.
 */
@Composable
internal fun LocalHomeCinemaTargetDiagnostics() {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Text(stringResource(R.string.erk_homecinema_open))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.erk_homecinema_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.erk_homecinema_denon_title))
                Text(stringResource(R.string.erk_homecinema_denon_capabilities))
                Text(stringResource(R.string.erk_homecinema_arc))
                Text(stringResource(R.string.erk_homecinema_hdmi_audio))
                Text(stringResource(R.string.erk_homecinema_h2_title))
                Text(stringResource(R.string.erk_homecinema_h2_capabilities))
                Text(stringResource(R.string.erk_homecinema_topology))
                Text(stringResource(R.string.erk_homecinema_4k_signal))
                Text(stringResource(R.string.erk_homecinema_verify))
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) {
                Text(stringResource(R.string.erk_tracks_done))
            }
        },
    )
}
