package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val round = (0..240).map { it / 240f }

class SoundBarsTest {
    private fun heights(phase: Float, swing: Float = 1f, loudness: Float = 1f) = soundBars.map { it.height(phase, swing, loudness) }

    @Test
    fun theBarsAreThoseOfTheIcon() {
        assertEquals(listOf(4f, 8f, 12f, 16f, 20f), soundBars.map { it.x })
        assertEquals(listOf(2f, 10f, 16f, 10f, 2f), soundBars.map { it.rest })
    }

    @Test
    fun withoutSoundTheyStandAsInTheIconWhateverTheMicrophoneHears() = round.forEach { phase ->
        assertEquals(soundBars.map { it.rest }, heights(phase, swing = 0f, loudness = phase))
    }

    @Test
    fun aRoundEndsWhereItStarts() = heights(0f).zip(heights(1f)).forEach { (start, end) -> assertEquals(start, end, 0.001f) }

    @Test
    fun theyMoveOutOfStep() {
        val risen = round.map { phase -> soundBars.zip(heights(phase)).map { (bar, height) -> height > bar.rest } }
        soundBars.indices.forEach { one ->
            (one + 1..soundBars.lastIndex).filter { it - one == 1 }.forEach { next -> assertTrue(risen.any { it[one] != it[next] }, "$one and $next") }
        }
    }

    @Test
    fun noBarLeavesTheIconOrVanishes() = round.flatMap { heights(it) + heights(it, loudness = 0f) }.forEach { height ->
        assertTrue(height > 0f && height + iconStroke(television = true) <= ICON_GRID, "$height")
    }

    @Test
    fun aLouderVoiceMakesThemTaller() = round.forEach { phase ->
        heights(phase, loudness = 0f).zip(heights(phase, loudness = 1f)).forEach { (quiet, loud) -> assertTrue(quiet < loud) }
    }
}
