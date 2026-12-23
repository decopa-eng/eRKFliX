package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdAvatar
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfile

private fun avatarColor(avatar: HouseholdAvatar): Color = when (avatar) {
    HouseholdAvatar.DEFAULT -> Color(0xFF424A55)
    HouseholdAvatar.GOLD -> Color(0xFF8B621C)
    HouseholdAvatar.SILVER -> Color(0xFF576573)
    HouseholdAvatar.JADE -> Color(0xFF176E54)
    HouseholdAvatar.SAPPHIRE -> Color(0xFF345A96)
    HouseholdAvatar.RUBY -> Color(0xFF8F3651)
}

private fun avatarLabel(avatar: HouseholdAvatar): Int = when (avatar) {
    HouseholdAvatar.DEFAULT -> R.string.erk_avatar_default
    HouseholdAvatar.GOLD -> R.string.erk_avatar_gold
    HouseholdAvatar.SILVER -> R.string.erk_avatar_silver
    HouseholdAvatar.JADE -> R.string.erk_avatar_jade
    HouseholdAvatar.SAPPHIRE -> R.string.erk_avatar_sapphire
    HouseholdAvatar.RUBY -> R.string.erk_avatar_ruby
}

@Composable
internal fun HouseholdAvatarBadge(profile: HouseholdProfile) {
    val initial = profile.name.trim().firstOrNull()?.uppercase().orEmpty()
    Box(
        modifier = Modifier.size(28.dp)
            .background(avatarColor(HouseholdAvatar.fromKey(profile.avatar)), CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun HouseholdAvatarControls(
    profile: HouseholdProfile,
    busy: Boolean,
    onChange: (HouseholdAvatar) -> Unit,
) {
    var open by remember(profile.id) { mutableStateOf(false) }
    TextButton(enabled = !busy, onClick = { open = true }) {
        Text(stringResource(R.string.erk_avatar_edit))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.erk_avatar_edit)) },
        text = {
            Column {
                HouseholdAvatar.entries.forEach { avatar ->
                    val current = HouseholdAvatar.fromKey(profile.avatar) == avatar
                    TextButton(
                        enabled = !busy,
                        onClick = { open = false; onChange(avatar) },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            HouseholdAvatarBadge(profile.copy(avatar = avatar.key))
                            val name = stringResource(avatarLabel(avatar))
                            Text(if (current) stringResource(R.string.erk_household_selected, name) else name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.erk_household_cancel)) }
        },
    )
}
