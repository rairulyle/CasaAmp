package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfirmingTest {
    private var time = 10_000L
    private val confirming = Confirming { time }

    @Test fun aDoublePressOnlyAsks() {
        assertFalse(confirming.press())
        time += 120
        assertFalse(confirming.press())
        time += 300
        assertFalse(confirming.press())
        assertTrue(confirming.asking)
    }

    @Test fun aLaterPressAnswers() {
        confirming.press()
        time += 500
        assertTrue(confirming.press())
        assertFalse(confirming.asking)
    }

    @Test fun aQuestionTakenBackIsAskedAgain() {
        confirming.press()
        confirming.drop()
        time += 5_000
        assertFalse(confirming.press())
        assertTrue(confirming.asking)
    }
}
