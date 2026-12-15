package com.skullpluggery.casaamp.ui.common.effects

import kotlin.test.Test
import kotlin.test.assertEquals

class EffectsTest {
    @Test
    fun blursOnlyFromAndroid12WithEffectsOn() {
        assertEquals(Effects(blur = true, motion = true), effectsFor(sdkInt = 31, reduceEffects = false))
        assertEquals(Effects(blur = false, motion = true), effectsFor(sdkInt = 30, reduceEffects = false))
    }

    @Test
    fun reducedEffectsStopBlurAndMotion() {
        assertEquals(Effects(blur = false, motion = false), effectsFor(sdkInt = 36, reduceEffects = true))
    }
}
