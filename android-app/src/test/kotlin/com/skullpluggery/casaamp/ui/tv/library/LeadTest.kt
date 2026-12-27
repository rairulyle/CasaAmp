package com.skullpluggery.casaamp.ui.tv.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LeadTest {
    @Test fun cardsKeepTheirColumnWhateverCameInFront() {
        listOf(2, 4, 5, 6).forEach { columns ->
            listOf(0, 96, 95, 191, 1).forEach { added -> assertEquals(0, (leadOf(added, columns) + added) % columns, "$added in front of $columns columns") }
        }
        assertEquals(0, leadOf(96, 6))
        assertEquals(1, leadOf(95, 6))
    }
}
