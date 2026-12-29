package com.skullpluggery.casaamp.ui.tv.frame

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopBarLayoutTest {
    private val width = 1000
    private val gap = 24
    private val player = 240
    private val places = 360

    private fun layout(left: Int, speakerWanted: Int): Pair<Int, Int> {
        val right = speakerWanted.coerceAtMost(rightRoom(width, left, places, gap))
        return centreStart(width, left, places, right, gap) to right
    }

    private fun assertClear(left: Int, start: Int, right: Int) {
        assertTrue(start >= left + gap, "destinations under the player at $start")
        assertTrue(start + places + gap <= width - right, "speaker group of $right over the destinations at $start")
    }

    @Test fun theDestinationsStayCentredWhenThereIsRoom() {
        val (start, right) = layout(player, speakerWanted = 136)
        assertEquals(136, right)
        assertEquals((width - places) / 2, start)
        assertClear(player, start, right)
    }

    @Test fun theDestinationsYieldToALongSpeakerLabelRatherThanBeingCovered() {
        val (start, right) = layout(player, speakerWanted = 330)
        assertEquals(330, right)
        assertTrue(start < (width - places) / 2)
        assertClear(player, start, right)
    }

    @Test fun aLabelLongerThanTheRoomLeftIsCutToThatRoom() {
        val (start, right) = layout(player, speakerWanted = 900)
        assertEquals(width - player - places - 2 * gap, right)
        assertEquals(player + gap, start)
        assertClear(player, start, right)
    }

    @Test fun byTouchThePlayerTakesWhatTheOthersLeave() {
        assertEquals(1000 - 360 - 136 - 2 * gap, playerRoom(1000, places, right = 136, gap, least = 240, most = 500))
        assertEquals(240, playerRoom(700, places, right = 136, gap, least = 240, most = 500))
        assertEquals(500, playerRoom(2000, places, right = 136, gap, least = 240, most = 500))
        assertEquals(240, playerRoom(2000, places, right = 136, gap, least = 240, most = 240), "a television's keeps its width")
    }

    @Test fun onANarrowBarTheDestinationsStepRightOfThePlayer() {
        val narrow = 864
        val start = centreStart(narrow, player, places, right = 136, gap)
        assertEquals(player + gap, start)
        assertTrue(start + places + gap <= narrow - 136)
    }
}
