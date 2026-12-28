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

    @Test fun aFocusedChipComesWholeWithTheStartOfItsNeighbor() {
        val spec = ScrollOnlyAsNeeded(margin = 128f)
        assertEquals(0f, spec.calculateScrollDistance(offset = 300f, size = 200f, containerSize = 1_000f))
        assertEquals(78f, spec.calculateScrollDistance(offset = 750f, size = 200f, containerSize = 1_000f))
        assertEquals(-108f, spec.calculateScrollDistance(offset = 20f, size = 200f, containerSize = 1_000f))
    }
}
