package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals

class CardLinesTest {
    @Test fun theLinesStandAroundTheCurrentOne() {
        assertEquals(listOf(-10, 24, 80), lineTops(listOf(22, 44, 22), current = 1, at = 24, gap = 12))
        assertEquals(emptyList(), lineTops(emptyList(), current = 0, at = 24, gap = 12))
    }

    @Test fun aLineThatDoesNotFitWholeIsNotShown() {
        assertEquals(1f, lineShows(top = 0f, height = 22, room = 100, over = 14f))
        assertEquals(1f, lineShows(top = 78f, height = 22, room = 100, over = 14f))
        assertEquals(0.5f, lineShows(top = 85f, height = 22, room = 100, over = 14f))
        assertEquals(0f, lineShows(top = 92f, height = 22, room = 100, over = 14f))
        assertEquals(0f, lineShows(top = -14f, height = 22, room = 100, over = 14f))
    }
}
