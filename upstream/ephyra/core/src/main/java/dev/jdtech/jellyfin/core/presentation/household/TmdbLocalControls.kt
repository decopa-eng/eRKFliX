package dev.jdtech.jellyfin.core.presentation.household

import android.graphics.Bitmap
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import dev.jdtech.jellyfin.application.metadata.port.LocalMetadataBindingRecovery
import dev.jdtech.jellyfin.application.metadata.service.LocalMetadataService
import dev.jdtech.jellyfin.application.metadata.service.TmdbSessionController
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.domain.metadata.model.MetadataEpisode
import dev.jdtech.jellyfin.domain.metadata.model.MetadataKind
import dev.jdtech.jellyfin.domain.metadata.model.MetadataId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Injected by the app roots; no direct adapter dependency from core.
 * Artwork function takes only a verified preview's poster or backdrop path.
 */
class TmdbUiAccess(
    val session: TmdbSessionController,
    val selections: LocalMetadataService,
    private val load: suspend (String) -> Bitmap?,
) {
    suspend fun artwork(preview: LocalMetadataService.Preview, backdrop: Boolean = false): Bitmap? {
        selections.verify(preview)
        val url = (if (backdrop) preview.details.backdrop else preview.details.match.poster) ?: return null
        val bitmap = load(url)
        try {
            selections.verify(preview)
            return bitmap
        } catch (e: Exception) {
            bitmap?.recycle()
            throw e
        }
    }
}

/** No saved token state, auto-provisioning or background search. */
@Composable
internal fun TmdbSettingsPanel(access: TmdbUiAccess, enabled: Boolean, profileId: String) {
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
            TmdbRecoveryPanel(access, profileId, enabled && !busy)
        }
    }
}

/** Explicit inspection before destructive, device-wide metadata-only recovery. */
@Composable
internal fun TmdbRecoveryPanel(access: TmdbUiAccess, profileId: String?, enabled: Boolean) {
    var busy by remember(profileId) { mutableStateOf(false) }
    var confirm by remember(profileId) { mutableStateOf(false) }
    var message by remember(profileId) { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) confirm = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun perform(action: suspend () -> Unit) {
        if (!enabled || busy) return
        busy = true
        message = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = R.string.erk_tmdb_recovery_unavailable }
            finally { busy = false }
        }
    }
    TextButton(enabled = enabled && !busy, onClick = {
        perform {
            if (access.session.recoveryStatus(profileId) == LocalMetadataBindingRecovery.Status.CORRUPT) {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) confirm = true
            } else message = R.string.erk_tmdb_recovery_healthy
        }
    }) { Text(stringResource(R.string.erk_tmdb_recovery_check)) }
    message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
    if (confirm && enabled) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.erk_tmdb_recovery_title)) },
            text = { Text(stringResource(R.string.erk_tmdb_recovery_warning)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    confirm = false
                    perform {
                        message = if (access.session.recoverCorruptBindings(profileId)) R.string.erk_tmdb_recovery_done
                            else R.string.erk_tmdb_recovery_healthy
                    }
                }) { Text(stringResource(R.string.erk_tmdb_recovery_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.erk_household_cancel)) }
            },
        )
    }
}

@Composable
internal fun TmdbSelectionDialog(access: TmdbUiAccess, record: LocalMetadataScope, onDismiss: () -> Unit) {
    var selection by remember(record) { mutableStateOf<LocalMetadataService.Selection?>(null) }
    var results by remember(record) { mutableStateOf<LocalMetadataService.Results?>(null) }
    var detailPreview by remember(record) { mutableStateOf<LocalMetadataService.Preview?>(null) }
    var artwork by remember(record) { mutableStateOf<Bitmap?>(null) }
    var showingBackdrop by remember(record) { mutableStateOf(false) }
    var selectedSeason by remember(record) { mutableStateOf<Int?>(null) }
    var episodes by remember(record) { mutableStateOf<List<MetadataEpisode>>(emptyList()) }
    var seasonLimit by remember(record) { mutableStateOf(12) }
    var episodeLimit by remember(record) { mutableStateOf(12) }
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
    fun resetPreview() {
        detailPreview = null
        artwork = null
        showingBackdrop = false
        selectedSeason = null
        episodes = emptyList()
        seasonLimit = 12
        episodeLimit = 12
    }
    fun resetResult() { results = null; resetPreview() }
    fun preview(selected: LocalMetadataService.Selection, admitted: LocalMetadataService.Results?, id: MetadataId) {
        resetPreview()
        perform {
            val info = access.selections.preview(selected, admitted, id)
            val art = try { access.artwork(info) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            try { access.selections.verify(info) }
            catch (e: Exception) { art?.recycle(); throw e }
            detailPreview = info
            artwork = art
        }
    }
    val current = selection
    val verified = detailPreview
    val chosen = verified?.details
    val found = results
    val validYear = year.isEmpty() || year.toIntOrNull()?.let { it in 1870..2100 } == true
    val isTv = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    val resultFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var focusAfterSearch by remember(record) { mutableStateOf(false) }
    LaunchedEffect(busy, focusAfterSearch, found) {
        if (!busy && focusAfterSearch) {
            if (isTv) {
                // Restore the real actionable D-pad target after the editor closes.
                androidx.compose.runtime.withFrameNanos { }
                if (found?.matches?.isNotEmpty() == true) resultFocus.requestFocus()
                else searchFocus.requestFocus()
            }
            // Do not invalidate the effect's key before the frame/focus work ends.
            focusAfterSearch = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.erk_tmdb_match)) },
        text = {
            // The editor belongs to the dialog window, not the parent activity.
            val keyboard = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            fun finishEditor(clear: Boolean = !isTv) {
                if (clear) focusManager.clearFocus(force = true)
                keyboard?.hide()
            }
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.erk_tmdb_manual))
                current?.current?.let { linked ->
                    Text(stringResource(R.string.erk_tmdb_bound))
                    TextButton(enabled = !busy, onClick = {
                        finishEditor()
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
                    modifier = Modifier.focusRequester(searchFocus),
                    onClick = {
                        val selected = current ?: return@Button
                        val query = title
                        val queryKind = kind
                        val queryYear = year.toIntOrNull()
                        finishEditor(clear = true)
                        resetResult()
                        focusAfterSearch = true
                        perform { results = access.selections.search(selected, query, queryKind, queryYear) }
                    }) { Text(stringResource(R.string.erk_tmdb_search)) }
                if (found != null && found.matches.isEmpty()) Text(stringResource(R.string.erk_records_no_match))
                for ((index, match) in found?.matches.orEmpty().withIndex()) {
                    TextButton(enabled = !busy, onClick = {
                        val selected = current ?: return@TextButton
                        finishEditor()
                        preview(selected, found, match.id)
                    }, modifier = Modifier.fillMaxWidth().then(
                        if (index == 0) Modifier.focusRequester(resultFocus) else Modifier
                    )) {
                        Text(listOfNotNull(match.title, match.year?.toString()).joinToString(" · "))
                    }
                }
                if (chosen != null && verified != null) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            artwork?.let { bitmap ->
                                Image(remember(bitmap) { bitmap.asImageBitmap() }, chosen.match.title,
                                    modifier = if (showingBackdrop) Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                        else Modifier.size(width = 112.dp, height = 168.dp),
                                    contentScale = ContentScale.Fit)
                            }
                            val targetBackdrop = !showingBackdrop
                            val targetExists = if (targetBackdrop) chosen.backdrop != null else chosen.match.poster != null
                            if (targetExists) {
                                TextButton(enabled = !busy, onClick = {
                                    finishEditor()
                                    artwork = null
                                    perform {
                                        artwork = access.artwork(verified, targetBackdrop)
                                        showingBackdrop = targetBackdrop
                                    }
                                }) {
                                    Text(stringResource(if (targetBackdrop) R.string.erk_tmdb_show_backdrop else R.string.erk_tmdb_show_poster))
                                }
                            }
                            Text(chosen.match.title, style = MaterialTheme.typography.titleLarge)
                            chosen.rating?.let { Text(stringResource(R.string.erk_tmdb_rating, it)) }
                            chosen.overview?.let { Text(it) }
                            if (chosen.genres.isNotEmpty()) Text(chosen.genres.joinToString(" · "))
                            if (chosen.cast.isNotEmpty()) Text(stringResource(R.string.erk_tmdb_cast, chosen.cast.joinToString(", ")))
                            if (chosen.directors.isNotEmpty()) Text(stringResource(R.string.erk_tmdb_directors, chosen.directors.joinToString(", ")))
                            val seasons = chosen.seasons.filter { it.number in 0..1000 }.distinctBy { it.number }.sortedBy { it.number }
                            if (chosen.match.id.kind == MetadataKind.TV && seasons.isNotEmpty()) {
                                Text(stringResource(R.string.erk_tmdb_seasons), style = MaterialTheme.typography.titleMedium)
                                for (season in seasons.take(seasonLimit)) {
                                    TextButton(enabled = !busy, onClick = {
                                        finishEditor()
                                        selectedSeason = null
                                        episodes = emptyList()
                                        episodeLimit = 12
                                        perform {
                                            episodes = access.selections.episodes(verified, season.number)
                                            selectedSeason = season.number
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) {
                                        Text(season.title)
                                    }
                                }
                                if (seasons.size > seasonLimit) {
                                    TextButton(enabled = !busy, onClick = { seasonLimit += 12 }) {
                                        Text(stringResource(R.string.erk_records_more))
                                    }
                                }
                                selectedSeason?.let { number ->
                                    Text(stringResource(R.string.erk_tmdb_episode_header, number), style = MaterialTheme.typography.titleMedium)
                                    if (episodes.isEmpty()) Text(stringResource(R.string.erk_records_no_match))
                                    for (episode in episodes.take(episodeLimit)) {
                                        Text(stringResource(R.string.erk_tmdb_episode_title, episode.number, episode.title),
                                            style = MaterialTheme.typography.titleSmall)
                                        episode.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 5) }
                                    }
                                    if (episodes.size > episodeLimit) {
                                        TextButton(enabled = !busy, onClick = { episodeLimit += 12 }) {
                                            Text(stringResource(R.string.erk_records_more))
                                        }
                                    }
                                }
                            }
                            val recommendations = chosen.recommendations.filter { it.id != chosen.match.id }.distinctBy { it.id }.take(12)
                            if (recommendations.isNotEmpty()) {
                                Text(stringResource(R.string.erk_tmdb_recommendations), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.erk_tmdb_recommendations_notice), style = MaterialTheme.typography.bodySmall)
                                for (match in recommendations) {
                                    Text(listOfNotNull(match.title, match.year?.toString()).joinToString(" · "))
                                }
                            }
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
