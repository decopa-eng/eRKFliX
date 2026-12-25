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
import java.text.Normalizer

/** A transient search query, never a persisted transcript. */
internal fun localVoiceQuery(results: List<String>?): String? =
    results.orEmpty().asSequence().take(3)
        .filter { it.length <= 720 }
        .map { raw ->
            Normalizer.normalize(raw.filterNot {
                it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
            }.trim(), Normalizer.Form.NFC)
        }
        .firstOrNull { it.isNotBlank() && it.length <= 180 }

/** Main-thread session identity. Invalidate before calling platform cancellation,
 * so late or reentrant callbacks cannot update a different search. */
internal class LocalVoiceSession {
    private var active: Any? = null
    fun begin(): Any {
        check(active == null)
        return Any().also { active = it }
    }
    fun isCurrent(token: Any): Boolean = active === token
    fun cancel() { active = null }
}

internal fun localVoiceAllowed(enabled: Boolean, resumed: Boolean, granted: Boolean): Boolean =
    enabled && resumed && granted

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
    fun availableNow(): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }.getOrDefault(false)
    var available by remember(context, lifecycle) { mutableStateOf(availableNow()) }
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val currentQuery by rememberUpdatedState(onQuery)
    val currentlyEnabled by rememberUpdatedState(enabled)
    val currentProfile by rememberUpdatedState(profileId)
    val currentPermissions by rememberUpdatedState(permissions)
    val gate = remember(profileId, context, lifecycle) { LocalVoiceSession() }
    var recognizer by remember(gate) { mutableStateOf<SpeechRecognizer?>(null) }
    var message by remember(gate) { mutableStateOf<Int?>(null) }

    fun stop() {
        gate.cancel()
        val previous = recognizer ?: return
        recognizer = null
        runCatching { previous.cancel() }
        runCatching { previous.destroy() }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Permission approval alone must not start recording.
        if (currentlyEnabled && currentProfile == profileId) {
            message = if (granted) R.string.erk_voice_ready else R.string.erk_voice_permission_denied
        }
    }
    DisposableEffect(gate, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    available = availableNow()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> {
                    resumed = false
                    stop()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    LaunchedEffect(recognizer, gate) {
        val pending = recognizer
        if (pending != null) {
            delay(20_000)
            if (recognizer === pending) {
                stop()
                message = R.string.erk_voice_failed
            }
        }
    }
    LaunchedEffect(enabled, gate) { if (!enabled) stop() }

    fun start() {
        if (!enabled || recognizer != null ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        available = availableNow()
        if (!available || Build.VERSION.SDK_INT < 31) return
        val granted = try {
            permissions.isGranted(Manifest.permission.RECORD_AUDIO)
        } catch (_: RuntimeException) {
            message = R.string.erk_voice_permission_denied
            return
        }
        if (!granted) {
            try {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: RuntimeException) {
                message = R.string.erk_voice_permission_denied
            }
            return
        }
        message = null
        try {
            val token = gate.begin()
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
                    if (!gate.isCurrent(token) || recognizer !== session) return
                    stop()
                    message = R.string.erk_voice_failed
                }
                override fun onResults(results: Bundle?) {
                    if (!gate.isCurrent(token) || recognizer !== session) return
                    val allowed = currentProfile == profileId && localVoiceAllowed(
                        currentlyEnabled,
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                        runCatching { currentPermissions.isGranted(Manifest.permission.RECORD_AUDIO) }.getOrDefault(false),
                    )
                    val query = if (allowed) runCatching {
                        localVoiceQuery(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                    }.getOrNull() else null
                    stop()
                    if (query != null) currentQuery(query)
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

    if (available) {
        TextButton(enabled = enabled && resumed, onClick = { if (recognizer != null) stop() else start() }) {
            Text(stringResource(if (recognizer != null) R.string.erk_voice_cancel else R.string.erk_voice_search))
        }
        message?.let { Text(stringResource(it)) }
    } else {
        Text(stringResource(R.string.erk_voice_unavailable))
    }
}
