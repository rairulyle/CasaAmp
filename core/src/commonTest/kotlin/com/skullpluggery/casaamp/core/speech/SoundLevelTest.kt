package com.skullpluggery.casaamp.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals

class SoundLevelTest {
    private fun heard(vararg levels: Float): List<Boolean> = SoundLevel().let { sound -> levels.map(sound::isSound) }

    @Test fun aQuietRoomIsNoSound() = assertEquals(listOf(false, false, false, false), heard(-2f, -1.5f, -2f, 0f))

    @Test fun aVoiceAboveTheRoomIsSound() = assertEquals(listOf(false, true, true, false), heard(-2f, 4f, 7f, -2f))

    @Test fun aSteadyNoiseIsNoSound() = assertEquals(listOf(false, false, false), heard(6f, 6.5f, 6f))

    @Test fun aVoiceThatWasThereFromTheStartIsSoundAfterItsFirstPause() = assertEquals(listOf(false, false, false, true), heard(7f, 7f, 0f, 7f))
}
