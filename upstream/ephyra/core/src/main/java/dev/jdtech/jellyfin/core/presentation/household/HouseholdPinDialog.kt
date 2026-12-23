package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.jdtech.jellyfin.application.profiles.service.ProfilePinHasher
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfile

internal enum class HouseholdPinAction { UNLOCK, CHANGE, REMOVE }

internal data class HouseholdPinRequest(val profile: HouseholdProfile, val action: HouseholdPinAction)

@Composable
internal fun HouseholdPinDialog(
    request: HouseholdPinRequest,
    onDismiss: () -> Unit,
    onConfirm: (String?, String?) -> Unit,
) {
    // Never rememberSaveable: credentials must not enter saved-instance state.
    var current by remember(request) { mutableStateOf("") }
    var next by remember(request) { mutableStateOf("") }
    var confirm by remember(request) { mutableStateOf("") }
    val needsCurrent = request.profile.pin != null
    val needsNew = request.action == HouseholdPinAction.CHANGE
    val valid = (!needsCurrent || ProfilePinHasher.isValid(current)) &&
        (!needsNew || (ProfilePinHasher.isValid(next) && next == confirm))

    @Composable
    fun Field(value: String, changed: (String) -> Unit, label: Int) {
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) changed(it) },
            label = { Text(stringResource(label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(when (request.action) {
            HouseholdPinAction.UNLOCK -> R.string.erk_pin_unlock
            HouseholdPinAction.CHANGE -> R.string.erk_pin_change
            HouseholdPinAction.REMOVE -> R.string.erk_pin_remove
        })) },
        text = {
            Column {
                Text(request.profile.name)
                if (needsCurrent) Field(current, { current = it }, R.string.erk_pin_current)
                if (needsNew) {
                    Field(next, { next = it }, R.string.erk_pin_new)
                    Field(confirm, { confirm = it }, R.string.erk_pin_confirm)
                }
                Text(stringResource(R.string.erk_pin_limit))
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val old = current.takeIf { needsCurrent }
                val replacement = next.takeIf { needsNew }
                current = ""; next = ""; confirm = ""
                onConfirm(old, replacement)
            }) { Text(stringResource(R.string.erk_tracks_done)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.erk_household_cancel)) }
        },
    )
}
