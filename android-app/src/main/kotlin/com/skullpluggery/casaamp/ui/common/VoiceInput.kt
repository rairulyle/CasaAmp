package com.skullpluggery.casaamp.ui.common

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.speech.bestHeard
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

val FieldButtonSize = 52.dp
val FieldButtonIconSize = 24.dp

/* The device's own speech recogniser. It is another app with its own screen and microphone permission, so this one
   needs none. A device can have no recogniser, or one that will not open. */
@Stable
class VoiceInput(available: Boolean, private val launch: () -> Unit = {}) {
    var available by mutableStateOf(available)
        private set
    private var listening = false

    /* Whether the recogniser is open now. */
    fun start(): Boolean {
        if (!available) return false
        if (listening) return true
        listening = true
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            refused()
        } catch (_: SecurityException) {
            refused()
        }
        return available
    }

    fun finished() {
        listening = false
    }

    private fun refused() {
        listening = false
        available = false
    }
}

/* The activity result registry keeps the answer for this place in the composition when the system recreates the app
   under the recogniser. Cancelling, hearing nothing and a recogniser's error all leave the text as it was. */
@Composable
fun rememberVoiceInput(prompt: String, onHeard: (String) -> Unit): VoiceInput {
    val packages = LocalContext.current.packageManager
    lateinit var voice: VoiceInput
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        voice.finished()
        if (result.resultCode == Activity.RESULT_OK) {
            bestHeard(result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty())?.let(onHeard)
        }
    }
    voice = remember(launcher, prompt) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        VoiceInput(available = intent.resolveActivity(packages) != null) { launcher.launch(intent) }
    }
    return voice
}

/* For beside a text field. It goes away when the recogniser will not open, so the field takes focus first. */
@Composable
fun VoiceButton(voice: VoiceInput, contentDescription: String, fieldFocus: FocusRequester, modifier: Modifier = Modifier) {
    if (!voice.available) return
    CasaIconButton(
        icon = Icons.Rounded.Mic,
        contentDescription = contentDescription,
        onClick = { if (!voice.start()) fieldFocus.tryRequestFocus() },
        size = FieldButtonSize,
        iconSize = FieldButtonIconSize,
        modifier = modifier,
    )
}
