package com.skullpluggery.casaamp.ui.common

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.skullpluggery.casaamp.core.speech.Dictation
import com.skullpluggery.casaamp.core.speech.SoundLevel
import com.skullpluggery.casaamp.core.speech.SpeechEvent
import com.skullpluggery.casaamp.core.speech.next
import com.skullpluggery.casaamp.playback.playbackLog

private const val SILENT_RECOGNISER_MILLIS = 10_000L

private val errorNames = mapOf(
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT to "ERROR_NETWORK_TIMEOUT",
    SpeechRecognizer.ERROR_NETWORK to "ERROR_NETWORK",
    SpeechRecognizer.ERROR_AUDIO to "ERROR_AUDIO",
    SpeechRecognizer.ERROR_SERVER to "ERROR_SERVER",
    SpeechRecognizer.ERROR_CLIENT to "ERROR_CLIENT",
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT to "ERROR_SPEECH_TIMEOUT",
    SpeechRecognizer.ERROR_NO_MATCH to "ERROR_NO_MATCH",
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY to "ERROR_RECOGNIZER_BUSY",
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to "ERROR_INSUFFICIENT_PERMISSIONS",
    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS to "ERROR_TOO_MANY_REQUESTS",
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED to "ERROR_SERVER_DISCONNECTED",
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED to "ERROR_LANGUAGE_NOT_SUPPORTED",
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE to "ERROR_LANGUAGE_UNAVAILABLE",
)
private val nothingSaid = setOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH)

internal fun speechErrorName(code: Int): String = errorNames[code] ?: "ERROR_$code"

internal val voiceLog = playbackLog("Voice")

internal fun speechIntent(prompt: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)

/* Listens once and writes what it hears into the field. Main thread only, as SpeechRecognizer demands. The log never
   carries the words. */
internal class SpeechTurn(
    private val context: Context,
    private val prompt: String,
    private val field: TextFieldState,
    private val onLoudness: (Float) -> Unit,
    private val onEnd: (heard: String?, failed: Boolean) -> Unit,
) : RecognitionListener {
    private val recogniser = SpeechRecognizer.createSpeechRecognizer(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val gaveUp = Runnable {
        voiceLog.w { "no answer for $SILENT_RECOGNISER_MILLIS ms" }
        on(SpeechEvent.Failed, failed = true)
    }

    /* A recogniser need not take the audio focus itself, and music playing here would drown the speaker's voice. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .build()
    private var dictation: Dictation = Dictation.Listening(field.text.toString())
    private var partials = 0
    private val sound = SoundLevel()

    fun start() {
        val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { it.serviceInfo.packageName }
        voiceLog.i { "start, recognisers: $services" }
        audio.requestAudioFocus(focus)
        recogniser.setRecognitionListener(this)
        try {
            recogniser.startListening(speechIntent(prompt).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        } catch (e: SecurityException) {
            voiceLog.w { "start refused: SecurityException" }
            release()
            throw e
        }
        waitForAnswer()
    }

    fun cancel(why: String) {
        if (dictation !is Dictation.Listening) return
        voiceLog.i { "cancel: $why" }
        on(SpeechEvent.Cancelled)
    }

    private fun on(event: SpeechEvent, failed: Boolean = false) {
        if (dictation !is Dictation.Listening) return
        val now = dictation.next(event, field.text.toString())
        dictation = now
        when (now) {
            is Dictation.Listening -> {
                show(now.shown)
                waitForAnswer()
            }
            is Dictation.Heard -> {
                release()
                voiceLog.i { "end: heard ${now.words.length} characters, $partials partials" }
                onEnd(now.words, false)
            }
            is Dictation.Stopped -> {
                release()
                voiceLog.i { "end: nothing used, $partials partials" }
                show(now.text)
                onEnd(null, failed)
            }
        }
    }

    private fun show(text: String) {
        if (field.text.toString() != text) field.setTextAndPlaceCursorAtEnd(text)
    }

    private fun waitForAnswer() {
        handler.removeCallbacks(gaveUp)
        handler.postDelayed(gaveUp, SILENT_RECOGNISER_MILLIS)
    }

    private fun release() {
        handler.removeCallbacks(gaveUp)
        recogniser.cancel()
        recogniser.destroy()
        audio.abandonAudioFocusRequest(focus)
    }

    private fun stage(name: String) {
        if (dictation !is Dictation.Listening) return
        voiceLog.i { name }
        waitForAnswer()
    }

    private fun Bundle?.candidates(): List<String> = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()

    override fun onReadyForSpeech(params: Bundle?) = stage("ready")

    override fun onBeginningOfSpeech() = stage("speech began")

    override fun onEndOfSpeech() = stage("speech ended")

    override fun onPartialResults(partialResults: Bundle?) {
        partials++
        voiceLog.i { "partial $partials" }
        on(SpeechEvent.Partial(partialResults.candidates()))
    }

    override fun onResults(results: Bundle?) {
        val candidates = results.candidates()
        voiceLog.i { "final: ${candidates.size} candidates, first ${candidates.firstOrNull()?.length ?: 0} characters" }
        on(SpeechEvent.Final(candidates))
    }

    override fun onError(error: Int) {
        voiceLog.w { "error: ${speechErrorName(error)}" }
        on(SpeechEvent.Failed, failed = error !in nothingSaid)
    }

    override fun onRmsChanged(rmsdB: Float) {
        if (dictation !is Dictation.Listening) return
        onLoudness(sound.loudness(rmsdB))
        if (sound.isSound(rmsdB)) waitForAnswer()
    }

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
