package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EffectsTest {
    @Test
    fun reducedEffectsStopMotion() {
        assertEquals(Effects(motion = true), effectsFor(reduceEffects = false))
        assertEquals(Effects(motion = false), effectsFor(reduceEffects = true))
    }

    @Test
    fun theRecordTurnsOnlyWhilePlayingWithMotion() {
        assertTrue(Effects(motion = true).turnsRecord(playing = true))
        assertFalse(Effects(motion = true).turnsRecord(playing = false))
        assertFalse(Effects(motion = false).turnsRecord(playing = true))
    }
}
