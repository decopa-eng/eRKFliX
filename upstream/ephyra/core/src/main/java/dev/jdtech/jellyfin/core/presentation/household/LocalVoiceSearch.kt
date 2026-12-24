package dev.jdtech.jellyfin.core.presentation.household

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.jdtech.jellyfin.application.device.port.RuntimePermissions
import dev.jdtech.jellyfin.core.R
import kotlinx.coroutines.delay

/** A transient search query, never a persisted transcript. */
internal fun localVoiceQuery(results: List<String>?): String? =
    results.orEmpty().asSequence()
        .map { it.filterNot(Char::isISOControl).trim() }
        .firstOrNull { it.isNotBlank() && it.length <= 180 }

/** Phone-only, explicit, bounded on-device recognition. No default/cloud recognizer. */
@Composable
internal fun LocalVoiceSearch(
    profileId: String,
    enabled: Boolean,
    permissions: RuntimePermissions,
    onQuery: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val available = remember(context) {
        Build.VERSION.SDK_INT >= 31 && runCatching {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        }.getOrDefault(false)
    }
    if (!available) return
    val currentQuery by rememberUpdatedState(onQuery)
    val currentlyEnabled by rememberUpdatedState(enabled)
    var recognizer by remember(profileId) { mutableStateOf<SpeechRecognizer?>(null) }
    var message by remember(profileId) { mutableStateOf<Int?>(null) }

    fun stop() {
        val previous = recognizer ?: return
        recognizer = null
        runCatching { previous.cancel() }
        runCatching { previous.destroy() }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Permission approval alone must not start recording.
        message = if (granted) R.string.erk_voice_ready else R.string.erk_voice_permission_denied
    }
    DisposableEffect(profileId, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    LaunchedEffect(recognizer) {
        if (recognizer != null) {
            delay(20_000)
            stop()
            message = R.string.erk_voice_failed
        }
    }
    LaunchedEffect(enabled) { if (!enabled) stop() }

    fun start() {
        if (!enabled || recognizer != null || Build.VERSION.SDK_INT < 31 ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (!permissions.isGranted(Manifest.permission.RECORD_AUDIO)) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        message = null
        try {
            val session = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = session
            session.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) {
                    if (recognizer !== session) return
                    stop()
                    message = R.string.erk_voice_failed
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== session) return
                    val query = localVoiceQuery(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                    stop()
                    if (query != null && currentlyEnabled && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) currentQuery(query)
                    else message = R.string.erk_voice_failed
                }
            })
            session.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            })
        } catch (_: RuntimeException) {
            stop()
            message = R.string.erk_voice_failed
        }
    }

    TextButton(enabled = enabled, onClick = { if (recognizer != null) stop() else start() }) {
        Text(stringResource(if (recognizer != null) R.string.erk_voice_cancel else R.string.erk_voice_search))
    }
    message?.let { Text(stringResource(it)) }
}
