package com.skullpluggery.casaamp.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals

class DictationTest {
    private val start = Dictation.Listening(before = "kettle")
    private val partly = Dictation.Listening(before = "kettle", words = "quiet")

    private fun Dictation.after(event: SpeechEvent) = next(event, fieldText = (this as? Dictation.Listening)?.shown.orEmpty())

    @Test
    fun wordsShowAsTheyComeAndTheFinalOnesCount() {
        val listening = start.after(SpeechEvent.Partial(listOf("quiet")))
        assertEquals(partly, listening)
        assertEquals(Dictation.Heard("quiet quill"), listening.after(SpeechEvent.Final(listOf("quiet quill", "quiet quilt"))))
    }

    @Test
    fun aBlankPartialChangesNothing() {
        assertEquals<Dictation>(partly, partly.after(SpeechEvent.Partial(listOf(" "))))
        assertEquals<Dictation>(start, start.after(SpeechEvent.Partial(emptyList())))
    }

    @Test
    fun wordsAlreadyShownCountWhenNoFinalOnesCome() {
        listOf(SpeechEvent.Failed, SpeechEvent.Final(emptyList())).forEach {
            assertEquals(Dictation.Heard("quiet"), partly.after(it))
        }
    }

    @Test
    fun nothingHeardOrCancelledLeavesTheTextAsItWas() {
        listOf(SpeechEvent.Failed, SpeechEvent.Final(emptyList()), SpeechEvent.Cancelled).forEach {
            assertEquals(Dictation.Stopped("kettle"), start.after(it))
        }
        assertEquals(Dictation.Stopped("kettle"), partly.after(SpeechEvent.Cancelled))
    }

    @Test
    fun textChangedWhileListeningIsKept() {
        listOf(SpeechEvent.Partial(listOf("quiet quill")), SpeechEvent.Final(listOf("quiet quill")), SpeechEvent.Failed, SpeechEvent.Cancelled).forEach {
            assertEquals(Dictation.Stopped("velmora"), partly.next(it, fieldText = "velmora"))
        }
    }

    @Test
    fun anAnswerAfterTheEndIsIgnored() {
        listOf(Dictation.Stopped("kettle"), Dictation.Heard("quill")).forEach {
            assertEquals(it, it.after(SpeechEvent.Final(listOf("late"))))
        }
    }
}
