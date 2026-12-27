package com.skullpluggery.casaamp.ui.tv.panels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LevelDragTest {
    @Test fun aFingerPutDownAnywhereChangesNothing() {
        assertNull(LevelDrag(from = 15).end())
    }

    @Test fun theLevelMovesByAsMuchAsTheFinger() {
        val drag = LevelDrag(from = 15)
        assertEquals(10, drag.move(0.1f, at = 1_000))
        assertEquals(-5, drag.move(-0.05f, at = 2_000))
    }

    @Test fun whatIsHeldBackBetweenTwoChangesComesWithTheNextOrAtTheEnd() {
        val drag = LevelDrag(from = 20)
        assertEquals(10, drag.move(0.1f, at = 1_000))
        assertNull(drag.move(0.1f, at = 1_020))
        assertNull(drag.move(0.1f, at = 1_040))
        assertEquals(20, drag.end())
        assertNull(drag.end())
    }

    @Test fun itStopsAtBothEnds() {
        assertEquals(20, LevelDrag(from = 80).move(0.9f, at = 1_000))
        assertEquals(-15, LevelDrag(from = 15).move(-0.9f, at = 1_000))
    }
}
