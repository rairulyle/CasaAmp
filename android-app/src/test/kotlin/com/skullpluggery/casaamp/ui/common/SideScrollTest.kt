package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class SideScrollTest {
    @Test fun aRowThatFitsHasNoFade() = assertEquals(0f to 0f, sideFades(scrolled = 0, hidden = 0, longest = 64f))

    @Test fun onlyAnEdgeThatHidesSomethingFades() {
        assertEquals(0f to 64f, sideFades(scrolled = 0, hidden = 300, longest = 64f))
        assertEquals(64f to 64f, sideFades(scrolled = 150, hidden = 300, longest = 64f))
        assertEquals(64f to 0f, sideFades(scrolled = 300, hidden = 300, longest = 64f))
        assertEquals(10f to 64f, sideFades(scrolled = 10, hidden = 300, longest = 64f))
    }

    private fun trim(room: Int, vararg sizes: Int): Int {
        val ends = sizes.runningReduce { end, size -> end + 6 + size }
        return endTrim(ends.zip(sizes.toList()) { end, size -> ChipPlace(end - size, end) }, room, shown = 128f, hidden = 64f)
    }

    @Test fun aRowThatFitsKeepsAllItsRoom() = assertEquals(0, trim(room = 412, 200, 206))

    @Test fun anEdgeThroughAChipStaysWhereItIs() = assertEquals(0, trim(room = 330, 200, 200, 200))

    @Test fun anEdgeBetweenTwoChipsMovesIntoTheOneBefore() {
        assertEquals(60, trim(room = 406, 200, 200, 200))
        assertEquals(66, trim(room = 412, 200, 200, 200))
    }

    @Test fun anEdgeThatHidesOnlyALetterOrShowsOnlyOneMovesToo() {
        assertEquals(40, trim(room = 386, 200, 200, 200))
        assertEquals(94, trim(room = 440, 200, 200, 200))
    }

    @Test fun aFocusedChipComesWholeWithTheStartOfItsNeighbor() {
        val spec = ScrollOnlyAsNeeded(margin = 128f)
        assertEquals(0f, spec.calculateScrollDistance(offset = 300f, size = 200f, containerSize = 1_000f))
        assertEquals(78f, spec.calculateScrollDistance(offset = 750f, size = 200f, containerSize = 1_000f))
        assertEquals(-108f, spec.calculateScrollDistance(offset = 20f, size = 200f, containerSize = 1_000f))
    }
}
