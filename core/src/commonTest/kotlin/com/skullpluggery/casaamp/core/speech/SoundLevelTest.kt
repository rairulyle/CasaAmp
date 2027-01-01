package com.skullpluggery.casaamp.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals

class SoundLevelTest {
    private fun heard(vararg levels: Float): List<Boolean> = SoundLevel().let { sound -> levels.map(sound::isSound) }

    private fun loudness(vararg levels: Float): List<Float> = SoundLevel().let { sound -> levels.map(sound::loudness) }

    @Test fun aQuietRoomIsNoSound() = assertEquals(listOf(false, false, false, false), heard(-2f, -1.5f, -2f, 0f))

    @Test fun aVoiceAboveTheRoomIsSound() = assertEquals(listOf(false, true, true, false), heard(-2f, 4f, 7f, -2f))

    @Test fun aSteadyNoiseIsNoSound() = assertEquals(listOf(false, false, false), heard(6f, 6.5f, 6f))

    @Test fun aVoiceThatWasThereFromTheStartIsSoundAfterItsFirstPause() = assertEquals(listOf(false, false, false, true), heard(7f, 7f, 0f, 7f))

    @Test fun aVoiceIsLouderTheFurtherItIsAboveTheRoom() = assertEquals(listOf(0f, 0.5f, 1f, 1f, 0f), loudness(-2f, 3f, 8f, 20f, -2f))

    @Test fun aSteadyNoiseIsAsQuietAsTheRoom() = assertEquals(listOf(0f, 0f), loudness(6f, 6f))
}
