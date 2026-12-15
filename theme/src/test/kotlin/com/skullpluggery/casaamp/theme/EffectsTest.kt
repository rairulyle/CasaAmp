package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class EffectsTest {
    @Test
    fun reducedEffectsStopMotion() {
        assertEquals(Effects(motion = true), effectsFor(reduceEffects = false))
        assertEquals(Effects(motion = false), effectsFor(reduceEffects = true))
    }
}
