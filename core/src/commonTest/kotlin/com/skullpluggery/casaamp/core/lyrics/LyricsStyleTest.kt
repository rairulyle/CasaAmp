package com.skullpluggery.casaamp.core.lyrics

import com.skullpluggery.casaamp.core.theme.LyricsLook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val FAINT: Float? = null

class LyricsStyleTest {
    private val lines = listOf(0L, 5_000L, 10_000L, 11_000L, 15_000L).mapIndexed { index, at -> LyricLine(at, "line $index") }
    private val styles = LyricsLook.entries.map { it.style }

    private fun LyricsStyle.looksAt(positionMs: Long, reading: Boolean = false) =
        currentLineIndex(lines, positionMs).let { current -> lines.indices.map { look(lineStand(it, current), reading) } }

    @Test fun aLineStandsWhereTheSongIs() {
        assertEquals(
            listOf(LineStand.PASSED, LineStand.JUST_PASSED, LineStand.CURRENT, LineStand.NEXT, LineStand.LATER),
            lines.indices.map { lineStand(it, currentLineIndex(lines, 10_500)) },
        )
        assertEquals(LineStand.NEXT, lineStand(0, currentLineIndex(lines, 0, shiftMs = 500)), "before the first line it is the next one")
    }

    @Test fun theCurrentLineIsTheBrightestSharpestAndLargestInEveryStyle() = styles.forEach { style ->
        val looks = style.looksAt(10_500)
        assertEquals(1f, looks[2].alpha)
        assertEquals(0f, looks[2].blur)
        (looks - looks[2]).forEach { assertTrue(it.alpha != 1f && it.scale < looks[2].scale, "$it") }
    }

    @Test fun cascadeAndBounceLookLikeClassicAndDifferInHowTheyMove() {
        val classic = LyricsLook.CLASSIC.style
        listOf(LyricsLook.CASCADE.style, LyricsLook.BOUNCE.style).forEach { style ->
            assertEquals(classic.looksAt(10_500), style.looksAt(10_500))
            assertTrue(style.rowDelayMs > 0 || style.hop > 0f)
        }
        assertEquals(0, classic.rowDelayMs)
        assertEquals(0f, classic.hop)
    }

    @Test fun spotlightShowsTheCurrentLineAndFaintlyTheNext() {
        val spotlight = LyricsLook.SPOTLIGHT.style
        assertEquals(listOf(0f, 0f, 1f, FAINT, 0f), spotlight.looksAt(10_500).map { it.alpha })
        assertEquals(listOf(FAINT, 0f, 0f, 0f, 0f), LyricsLook.SPOTLIGHT.style.let { style -> lines.indices.map { style.look(lineStand(it, -1), reading = false).alpha } })
        assertTrue(spotlight.hidesLines && spotlight.size > 1f)
        assertEquals(listOf(LyricsLook.SPOTLIGHT), LyricsLook.entries.filter { it.style.hidesLines })
    }

    @Test fun everyLineReadsWhileSomeoneLooksAround() = styles.forEach { style ->
        val looks = style.looksAt(10_500, reading = true)
        (looks - looks[2]).forEach {
            assertEquals(FAINT, it.alpha)
            assertEquals(0f, it.blur)
        }
    }

    @Test fun rowsFollowTheOneAboveThemUpToSoMany() {
        val cascade = LyricsLook.CASCADE.style
        assertEquals(listOf(0, 0, 1, 2), listOf(1, 2, 3, 4).map { cascade.rowDelay(it, lead = 2) / cascade.rowDelayMs })
        assertEquals(cascade.rowDelay(10, lead = 2), cascade.rowDelay(40, lead = 2))
        assertEquals(0, LyricsLook.CLASSIC.style.rowDelay(9, lead = 2))
    }

    @Test fun aStyleMovesInItsWayOnlyFromOneLineToTheNextAndWithTheTimeForIt() {
        val cascade = LyricsLook.CASCADE.style
        assertTrue(cascade.movesOn(lines, from = 0, to = 1))
        assertFalse(cascade.movesOn(lines, from = 1, to = 2), "the next line comes before the last row is there")
        assertTrue(LyricsLook.BOUNCE.style.movesOn(lines, from = 1, to = 2), "one line needs less time than the rows")
        assertFalse(cascade.movesOn(lines, from = 0, to = 3), "sought")
        assertFalse(cascade.movesOn(lines, from = 1, to = 0), "sought back")
        assertTrue(cascade.movesOn(lines, from = 3, to = 4), "nothing follows the last line")
    }

    @Test fun withReducedEffectsEveryStyleOnlyChangesTheLine() = LyricsLook.entries.forEach { look ->
        val still = look.style.still
        assertEquals(0, still.rowDelayMs)
        assertEquals(0f, still.hop)
        assertTrue(still.looksAt(10_500).all { it.blur == 0f })
        assertEquals(look.style.looksAt(10_500).map { it.alpha to it.scale }, still.looksAt(10_500).map { it.alpha to it.scale })
    }
}
