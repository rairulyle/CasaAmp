package com.skullpluggery.casaamp.ui.common

import android.speech.SpeechRecognizer
import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechTurnTest {
    @Test
    fun errorsAreLoggedByNameAndUnknownOnesByNumber() {
        assertEquals("ERROR_NO_MATCH", speechErrorName(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals("ERROR_INSUFFICIENT_PERMISSIONS", speechErrorName(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals("ERROR_99", speechErrorName(99))
    }
}
