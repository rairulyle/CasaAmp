package com.skullpluggery.casaamp.theme

import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun theBackdropIsRecordedForBlurOnlyUnderGlassThatMayBlur() {
        val effectsOn = Effects(blur = true, motion = true)
        assertTrue(recordsBackdrop(SurfaceStyle.GLASS, effectsOn))
        assertFalse(recordsBackdrop(SurfaceStyle.GLASS, effectsOn.copy(blur = false)))
        assertFalse(recordsBackdrop(SurfaceStyle.TONAL, effectsOn))
    }
}
