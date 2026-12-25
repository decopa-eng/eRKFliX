package dev.jdtech.jellyfin.core.presentation.household

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataScope
import dev.jdtech.jellyfin.application.metadata.service.LocalMetadataService
import dev.jdtech.jellyfin.application.metadata.service.TmdbSessionController
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.metadata.model.MetadataDetails
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Injected by the app roots; no direct adapter dependency from core.
 * Artwork function takes only a verified details object's poster path.
 */
class TmdbUiAccess(
    val session: TmdbSessionController,
    val selections: LocalMetadataService,
    private val load: suspend (String) -> Bitmap?,
) {
    suspend fun poster(selection: LocalMetadataService.Selection, details: MetadataDetails): Bitmap? {
        selections.verify(selection)
        val url = details.match.poster ?: return null
        val bitmap = load(url)
        try {
            selections.verify(selection)
            return bitmap
        } catch (e: Exception) {
            bitmap?.recycle()
            throw e
        }
    }
}

/** No saved token state, auto-provisioning or background search. */
@Composable
internal fun TmdbSettingsPanel(access: TmdbUiAccess, enabled: Boolean) {
    val state by access.session.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) expanded = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    TextButton(enabled = enabled, onClick = { expanded = !expanded }) {
        Text(stringResource(R.string.erk_tmdb_settings))
    }
    if (!expanded) return
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.erk_tmdb_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.erk_tmdb_privacy))
            Text(stringResource(R.string.erk_tmdb_credits), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.erk_tmdb_attribution), style = MaterialTheme.typography.bodySmall)
            if (!access.session.canActivate) {
                Text(stringResource(R.string.erk_tmdb_pending), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (state != TmdbSessionController.State.CLEANUP_REQUIRED) {
                OutlinedTextField(
                    value = token, onValueChange = { if (it.length <= 4096) token = it },
                    enabled = enabled && !busy, singleLine = true,
                    label = { Text(stringResource(R.string.erk_tmdb_token)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(enabled = enabled && !busy, onClick = {
                    val requested = token.takeIf { it.isNotEmpty() }
                    token = ""
                    perform { access.session.activate(requested) }
                }) { Text(stringResource(R.string.erk_tmdb_activate)) }
            }
            Text(stringResource(when (state) {
                TmdbSessionController.State.DISABLED -> R.string.erk_tmdb_disabled
                TmdbSessionController.State.ENABLED -> R.string.erk_tmdb_enabled
                TmdbSessionController.State.CLEANUP_REQUIRED -> R.string.erk_tmdb_cleanup
            }))
            TextButton(enabled = enabled && !busy, onClick = {
                token = ""
                perform { access.session.revoke() }
            }) { Text(stringResource(R.string.erk_tmdb_revoke)) }
            if (failed) Text(stringResource(R.string.erk_tmdb_error), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun TmdbSelectionDialog(access: TmdbUiAccess, record: LocalMetadataScope, onDismiss: () -> Unit) {
    var selection by remember(record) { mutableStateOf<LocalMetadataService.Selection?>(null) }
    var results by remember(record) { mutableStateOf<LocalMetadataService.Results?>(null) }
    var details by remember(record) { mutableStateOf<MetadataDetails?>(null) }
    var poster by remember(record) { mutableStateOf<Bitmap?>(null) }
    var title by remember(record) { mutableStateOf("") }
    var year by remember(record) { mutableStateOf("") }
    var kind by remember(record) { mutableStateOf(MetadataKind.MOVIE) }
    var busy by remember(record) { mutableStateOf(true) }
    var failed by remember(record) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val dismissLatest by rememberUpdatedState(onDismiss)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) dismissLatest()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(access, record) {
        try { selection = access.selections.open(record) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        failed = false
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    fun resetResult() { results = null; details = null; poster = null }
    fun preview(selected: LocalMetadataService.Selection, admitted: LocalMetadataService.Results?, id: MetadataId) {
        details = null
        poster = null
        perform {
            val info = access.selections.details(selected, admitted, id)
            val art = try { access.poster(selected, info) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            try { access.selections.verify(selected) }
            catch (e: Exception) { art?.recycle(); throw e }
            details = info
            poster = art
        }
    }
    val current = selection
    val chosen = details
    val found = results
    val validYear = year.isEmpty() || year.toIntOrNull()?.let { it in 1870..2100 } == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.erk_tmdb_match)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.erk_tmdb_manual))
                current?.current?.let { linked ->
                    Text(stringResource(R.string.erk_tmdb_bound))
                    TextButton(enabled = !busy, onClick = {
                        resetResult()
                        preview(current, null, linked)
                    }) { Text(stringResource(R.string.erk_tmdb_view_bound)) }
                }
                OutlinedTextField(title, { if (it.length <= 180) { title = it; resetResult() } },
                    enabled = !busy && current != null, singleLine = true,
                    label = { Text(stringResource(R.string.erk_tmdb_search_title)) },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(year, { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) { year = it; resetResult() } },
                    enabled = !busy && current != null, singleLine = true,
                    label = { Text(stringResource(R.string.erk_tmdb_year)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth())
                Row {
                    TextButton(enabled = !busy && kind != MetadataKind.MOVIE, onClick = { kind = MetadataKind.MOVIE; resetResult() }) { Text(stringResource(R.string.erk_tmdb_movie)) }
                    TextButton(enabled = !busy && kind != MetadataKind.TV, onClick = { kind = MetadataKind.TV; resetResult() }) { Text(stringResource(R.string.erk_tmdb_tv)) }
                }
                Button(enabled = !busy && current != null && title.isNotBlank() && validYear,
                    onClick = {
                        val selected = current ?: return@Button
                        val query = title
                        val queryKind = kind
                        val queryYear = year.toIntOrNull()
                        resetResult()
                        perform { results = access.selections.search(selected, query, queryKind, queryYear) }
                    }) { Text(stringResource(R.string.erk_tmdb_search)) }
                if (found != null && found.matches.isEmpty()) Text(stringResource(R.string.erk_records_no_match))
                for (match in found?.matches.orEmpty()) {
                    TextButton(enabled = !busy, onClick = {
                        val selected = current ?: return@TextButton
                        preview(selected, found, match.id)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(listOfNotNull(match.title, match.year?.toString()).joinToString(" · "))
                    }
                }
                if (chosen != null) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            poster?.let { bitmap ->
                                Image(remember(bitmap) { bitmap.asImageBitmap() }, chosen.match.title,
                                    modifier = Modifier.size(width = 112.dp, height = 168.dp), contentScale = ContentScale.Fit)
                            }
                            Text(chosen.match.title, style = MaterialTheme.typography.titleLarge)
                            chosen.rating?.let { Text(stringResource(R.string.erk_tmdb_rating, it)) }
                            chosen.overview?.let { Text(it) }
                            if (chosen.genres.isNotEmpty()) Text(chosen.genres.joinToString(" · "))
                            if (chosen.cast.isNotEmpty()) Text(stringResource(R.string.erk_tmdb_cast, chosen.cast.joinToString(", ")))
                            if (chosen.directors.isNotEmpty()) Text(stringResource(R.string.erk_tmdb_directors, chosen.directors.joinToString(", ")))
                            if (chosen.seasons.isNotEmpty()) Text(chosen.seasons.joinToString(" · ") { it.title })
                        }
                    }
                }
                if (busy) Text(stringResource(R.string.erk_tmdb_loading))
                if (failed) Text(stringResource(R.string.erk_tmdb_error), color = MaterialTheme.colorScheme.error)
                if (current?.current != null) {
                    TextButton(enabled = !busy, onClick = {
                        perform { access.selections.unbind(current); onDismiss() }
                    }) { Text(stringResource(R.string.erk_tmdb_unbind)) }
                }
            }
        },
        confirmButton = {
            Button(enabled = !busy && chosen != null && found != null, onClick = {
                if (chosen != null && found != null) perform { access.selections.confirm(found, chosen.match.id); onDismiss() }
            }) { Text(stringResource(R.string.erk_tmdb_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.erk_household_cancel)) } },
    )
}
