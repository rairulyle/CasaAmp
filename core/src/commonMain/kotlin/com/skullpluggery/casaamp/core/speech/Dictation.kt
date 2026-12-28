package com.skullpluggery.casaamp.core.speech

sealed interface SpeechEvent {
    data class Partial(val candidates: List<String>) : SpeechEvent
    data class Final(val candidates: List<String>) : SpeechEvent

    /** The recogniser gave an error or fell silent. */
    data object Failed : SpeechEvent
    data object Cancelled : SpeechEvent
}

/** One turn of speaking into a text field. Once over it stays over: a recogniser can still answer after it was stopped. */
sealed interface Dictation {
    /** [before] is the field's text when listening began, [words] what was heard since. */
    data class Listening(val before: String, val words: String? = null) : Dictation {
        val shown: String get() = words ?: before
    }

    data class Heard(val words: String) : Dictation

    /** Ended without words to use; [text] is what the field is left with. */
    data class Stopped(val text: String) : Dictation
}

/** [fieldText] is the field's text now: when someone changed it meanwhile, theirs is kept and listening ends. */
fun Dictation.next(event: SpeechEvent, fieldText: String): Dictation {
    if (this !is Dictation.Listening) return this
    if (fieldText != shown) return Dictation.Stopped(fieldText)
    return when (event) {
        is SpeechEvent.Partial -> bestHeard(event.candidates)?.let { copy(words = it) } ?: this
        is SpeechEvent.Final -> ended(bestHeard(event.candidates) ?: words)
        SpeechEvent.Failed -> ended(words)
        SpeechEvent.Cancelled -> ended(null)
    }
}

private fun Dictation.Listening.ended(heard: String?): Dictation = heard?.let { Dictation.Heard(it) } ?: Dictation.Stopped(before)
