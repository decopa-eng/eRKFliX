package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.application.profiles.service.HouseholdProfileService
import dev.jdtech.jellyfin.core.R

/**
 * The household hub does not construct a fake media-server session.
 * Existing server navigation (including its PIN gate) remains intact.
 */
@Composable
fun HouseholdStartGate(
    service: HouseholdProfileService,
    serverReady: Boolean,
    openExistingServer: Boolean = false,
    serverContent: @Composable () -> Unit,
) {
    var serverMode by rememberSaveable { mutableStateOf(openExistingServer && serverReady) }
    if (!serverMode) {
        HouseholdHome(service = service, onOpenServer = { serverMode = true })
    } else if (serverReady) {
        serverContent()
    } else {
        Column(Modifier.fillMaxSize()) {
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
