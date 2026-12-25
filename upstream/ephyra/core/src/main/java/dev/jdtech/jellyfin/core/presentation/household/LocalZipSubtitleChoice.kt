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
    AlertDialog(
        onDismissRequest = { request.answer.complete(null) },
        title = { Text(stringResource(R.string.erk_zip_choose)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                itemsIndexed(request.names) { index, name ->
                    Button(onClick = { request.answer.complete(index) }, modifier = Modifier.fillMaxWidth()) {
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { request.answer.complete(null) }) {
                Text(stringResource(R.string.erk_zip_skip))
            }
        },
    )
}
