package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdViewingState

internal fun positionLabel(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1000
    val hours = seconds / 3600
    val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (hours == 0L) "$minutes:$remainder" else "$hours:$minutes:$remainder"
}

/** Reopening requires both this profile's explicit opt-in and a current OS read grant. */
@Composable
internal fun HouseholdViewingList(
    profileId: String,
    viewing: List<HouseholdViewingState>,
    busy: Boolean,
    canReopen: (HouseholdViewingState) -> Boolean,
    onReopen: (HouseholdViewingState) -> Unit,
    onForget: (HouseholdViewingState) -> Unit,
) {
    var expanded by remember(profileId) { mutableStateOf(false) }
    var favoritesOnly by remember(profileId) { mutableStateOf(false) }
    var limit by remember(profileId) { mutableStateOf(20) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.erk_records_hide else R.string.erk_records_show))
    }
    if (!expanded) return

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { favoritesOnly = false; limit = 20 }, enabled = favoritesOnly) {
            Text(stringResource(R.string.erk_records_all))
        }
        TextButton(onClick = { favoritesOnly = true; limit = 20 }, enabled = !favoritesOnly) {
            Text(stringResource(R.string.erk_records_favorites))
        }
    }
    val records = viewing.asReversed().filter {
        it.profileId == profileId && it.media.provider == "local-document" &&
            (if (favoritesOnly) it.favorite else it.favorite || it.watched || it.positionMs > 0)
    }
    if (records.isEmpty()) Text(stringResource(R.string.erk_records_empty))
    for (record in records.take(limit)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(
                record.displayTitle ?: stringResource(R.string.erk_records_unnamed, record.media.item.take(8)),
                style = MaterialTheme.typography.titleMedium,
            )
            val status = if (record.watched) stringResource(R.string.erk_records_watched)
                else stringResource(R.string.erk_records_position, positionLabel(record.positionMs))
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (record.favorite) Text(stringResource(R.string.erk_records_is_favorite))
            if (record.reopenAllowed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onReopen(record) }, enabled = !busy && canReopen(record)) {
                        Text(stringResource(R.string.erk_records_reopen))
                    }
                    TextButton(onClick = { onForget(record) }, enabled = !busy) {
                        Text(stringResource(R.string.erk_records_forget_access))
                    }
                }
            }
        }
    }
    if (records.size > limit) {
        TextButton(onClick = { limit = (limit + 20).coerceAtMost(records.size) }) {
            Text(stringResource(R.string.erk_records_more))
        }
    }
    Text(stringResource(R.string.erk_records_reselect), style = MaterialTheme.typography.bodySmall)
}
