package com.skullpluggery.casaamp.ui.common

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.speech.bestHeard
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.flow.collectLatest

val FieldButtonSize = 52.dp
val FieldButtonIconSize = 24.dp

/* The device's own speech recogniser. A device can have none, or one that will not open. */
@Stable
class VoiceInput(available: Boolean, private val cancel: (String) -> Unit = {}, private val launch: () -> Unit = {}) {
    var available by mutableStateOf(available)
        private set

    /* Listening inside the app, which is for the app to show; a recogniser with its own screen shows it there. */
    var listening by mutableStateOf(false)
        private set

    /* From 0, a quiet room, to 1. */
    var loudness by mutableFloatStateOf(0f)
        private set
    private var open = false

    /* Whether the recogniser is open now, or the microphone permission is being asked for. */
    fun start(): Boolean {
        if (!available) return false
        if (open) return true
        open = true
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            refused()
        } catch (_: SecurityException) {
            refused()
        }
        return available
    }

    fun stop(why: String) = cancel(why)

    fun listens() {
        listening = true
    }

    fun hears(loudness: Float) {
        this.loudness = loudness
    }

    fun finished() {
        open = false
        listening = false
        loudness = 0f
    }

    private fun refused() {
        finished()
        available = false
    }
}

@Composable
fun rememberVoiceInput(prompt: String, field: TextFieldState, onHeard: (String) -> Unit): VoiceInput {
    val context = LocalContext.current
    val inApp = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    return if (inApp) rememberInAppVoice(prompt, field, onHeard) else rememberVoiceScreen(prompt, onHeard)
}

/* The recogniser's own screen does not hand the words back on some TVs (seen on a Homatics box with Google's
   assistant, 2026-12-28), so listening inside the app comes first. */
@Composable
private fun rememberInAppVoice(prompt: String, field: TextFieldState, onHeard: (String) -> Unit): VoiceInput {
    val context = LocalContext.current
    val heard by rememberUpdatedState(onHeard)
    val keyboard = LocalSoftwareKeyboardController.current
    val say by rememberUpdatedState(LocalSays.current)
    /* The messages lie where the keyboard would cover them. */
    val says = { text: Int ->
        keyboard?.hide()
        say(PlaybackMessage(text, MessageTone.Error))
    }
    lateinit var voice: VoiceInput
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        voiceLog.i { "microphone permission granted: $granted" }
        voice.finished()
        if (granted) voice.start() else says(R.string.voice_no_permission)
    }
    voice = remember(context, permission, prompt, field) {
        lateinit var input: VoiceInput
        var turn: SpeechTurn? = null
        input = VoiceInput(available = true, cancel = { why -> turn?.cancel(why) }) {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                voiceLog.i { "asking for the microphone permission" }
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                turn = SpeechTurn(context, prompt, field, onLoudness = input::hears) { words, failed ->
                    input.finished()
                    words?.let(heard)
                    if (failed) says(R.string.voice_failed)
                }.also { it.start() }
                input.listens()
            }
        }
        input
    }
    DisposableEffect(voice) { onDispose { voice.stop("screen left") } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { voice.stop("app paused") }
    /* Composed only while listening, so it is the newest handler and gets Back before the screen's own. */
    if (voice.listening) BackHandler { voice.stop("back") }
    return voice
}

/* The activity result registry keeps the answer for this place in the composition when the system recreates the app
   under the recogniser. Cancelling, hearing nothing and a recogniser's error all leave the text as it was. */
@Composable
private fun rememberVoiceScreen(prompt: String, onHeard: (String) -> Unit): VoiceInput {
    val packages = LocalContext.current.packageManager
    lateinit var voice: VoiceInput
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        voiceLog.i { "recogniser's screen closed, result ${result.resultCode}" }
        voice.finished()
        if (result.resultCode == Activity.RESULT_OK) {
            bestHeard(result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty())?.let(onHeard)
        }
    }
    voice = remember(launcher, prompt) {
        val intent = speechIntent(prompt)
        VoiceInput(available = intent.resolveActivity(packages) != null) {
            voiceLog.i { "opening the recogniser's screen" }
            launcher.launch(intent)
        }
    }
    return voice
}

/* For beside a text field. It goes away when the recogniser will not open, so the field takes focus first. */
@Composable
fun VoiceButton(voice: VoiceInput, contentDescription: String, fieldFocus: FocusRequester, modifier: Modifier = Modifier) {
    if (!voice.available) return
    CasaIconButton(
        onClick = {
            when {
                voice.listening -> voice.stop("pressed again")
                !voice.start() -> fieldFocus.tryRequestFocus()
            }
        },
        size = FieldButtonSize,
        modifier = modifier,
    ) {
        val icon = Modifier.size(FieldButtonIconSize).align(Alignment.Center)
        if (voice.listening) {
            SoundBars(sounds = true, contentDescription = stringResource(R.string.voice_stop), modifier = icon, loudness = rememberLoudness(voice))
        } else {
            CasaIcon(icon = AppIcons.Microphone, contentDescription = contentDescription, modifier = icon)
        }
    }
}

/* Recognisers tell the level a few times a second, and the bars glide from one to the next. */
@Composable
private fun rememberLoudness(voice: VoiceInput): () -> Float {
    val shown = remember(voice) { Animatable(0f) }
    LaunchedEffect(voice) { snapshotFlow { voice.loudness }.collectLatest { shown.animateTo(it) } }
    return shown::value
}
