package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.jdtech.jellyfin.core.R

/**
 * Keep an actual picker failure adjacent to the media actions. Reveal the
 * new error in the existing scroll container without taking D-pad focus,
 * simulating a document picker, or changing the media access authority.
 */
@Composable
internal fun HouseholdPickerError(reveal: Boolean = false) {
    val requester = remember { BringIntoViewRequester() }
    Text(
        text = stringResource(R.string.erk_local_picker_error),
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.bringIntoViewRequester(requester).semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (reveal) {
        LaunchedEffect(requester) {
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
    }
}
