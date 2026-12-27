package com.skullpluggery.casaamp.ui.tv.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GridStepsTest {
    private fun up(index: Int, lead: Int = 0, count: Int = 20, columns: Int = 6) = cardBeside(index, up = true, lead, count, columns)

    private fun down(index: Int, lead: Int = 0, count: Int = 20, columns: Int = 6) = cardBeside(index, up = false, lead, count, columns)

    @Test fun staysInItsColumn() {
        assertEquals(1, up(7))
        assertEquals(13, down(7))
    }

    @Test fun endsAtTheRowsThatAreLoaded() {
        (0..5).forEach { assertNull(up(it)) }
        (18..19).forEach { assertNull(down(it)) }
    }

    @Test fun aShorterLastRowGivesItsLastCard() {
        assertEquals(19, down(13))
        assertEquals(19, down(17))
    }

    @Test fun aFirstRowThatStartsFurtherRightKeepsTheColumns() {
        assertNull(up(1, lead = 4))
        assertEquals(0, up(2, lead = 4))
        assertEquals(1, up(7, lead = 4))
        assertEquals(6, down(0, lead = 4))
    }

    @Test fun aNarrowerWindowsRowsAreShorter() {
        assertEquals(3, up(7, columns = 4))
        assertEquals(11, down(7, columns = 4))
        assertNull(down(16, columns = 4))
    }
}
