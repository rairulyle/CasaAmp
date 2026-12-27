package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceInputTest {
    private var launches = 0

    @Test
    fun withoutARecogniserNothingIsStarted() {
        val voice = VoiceInput(available = false) { launches++ }
        assertFalse(voice.start())
        assertEquals(0, launches)
    }

    @Test
    fun aSecondPressWhileItListensOpensNoSecondRecogniser() {
        val voice = VoiceInput(available = true) { launches++ }
        assertTrue(voice.start())
        assertTrue(voice.start())
        assertEquals(1, launches)
        voice.finished()
        assertTrue(voice.start())
        assertEquals(2, launches)
    }

    @Test
    fun aRecogniserThatWillNotOpenIsNoLongerOffered() {
        val voice = VoiceInput(available = true) {
            launches++
            throw SecurityException()
        }
        assertFalse(voice.start())
        assertFalse(voice.available)
        assertFalse(voice.start())
        assertEquals(1, launches)
    }
}
