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
    fun whatFollowsTheSoundMovesOnlyWithItAndWithMotion() {
        assertTrue(Effects(motion = true).movesWhile(on = true))
        assertFalse(Effects(motion = true).movesWhile(on = false))
        assertFalse(Effects(motion = false).movesWhile(on = true))
    }
}
