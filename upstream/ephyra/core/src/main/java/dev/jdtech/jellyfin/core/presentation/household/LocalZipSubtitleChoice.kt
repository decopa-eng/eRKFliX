package dev.jdtech.jellyfin.core.presentation.household

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.ExternalSubtitle
import java.io.File
import java.util.function.BooleanSupplier
import kotlinx.coroutines.CompletableDeferred

typealias PrepareLocalZipSubtitle = suspend (Uri, File, BooleanSupplier, suspend (List<String>) -> Int?) -> ExternalSubtitle?

internal data class LocalZipChoiceRequest(val names: List<String>, val answer: CompletableDeferred<Int?>)

@Composable
internal fun LocalZipSubtitleChoice(request: LocalZipChoiceRequest) {
    val isTv = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    val initialFocus = remember(request) { FocusRequester() }
    AlertDialog(
        onDismissRequest = { request.answer.complete(null) },
        title = { Text(stringResource(R.string.erk_zip_choose)) },
        text = {
            if (isTv && request.names.isNotEmpty()) {
                LaunchedEffect(request) { initialFocus.requestFocus() }
            }
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                itemsIndexed(request.names) { index, name ->
                    Button(
                        onClick = { request.answer.complete(index) },
                        modifier = Modifier.fillMaxWidth().then(
                            if (isTv && index == 0) Modifier.focusRequester(initialFocus) else Modifier
                        ),
                    ) {
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {
            // Initial focus is not a selection. The user must press OK on an entry.
            TextButton(onClick = { request.answer.complete(null) }) {
                Text(stringResource(R.string.erk_zip_skip))
            }
        },
    )
}
