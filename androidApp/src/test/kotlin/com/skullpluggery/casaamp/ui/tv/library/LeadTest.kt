package com.skullpluggery.casaamp.ui.tv.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LeadTest {
    @Test fun cardsKeepTheirColumnWhateverCameInFront() {
        listOf(0, 96, 95, 191, 1).forEach { added -> assertEquals(0, (leadOf(added) + added) % 6, "$added in front") }
        assertEquals(0, leadOf(96))
        assertEquals(1, leadOf(95))
    }
}
