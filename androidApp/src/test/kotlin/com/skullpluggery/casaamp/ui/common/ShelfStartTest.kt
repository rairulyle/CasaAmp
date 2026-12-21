package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShelfStartTest {
    @Test
    fun aShelfRestoredWithTheOrderItHadStaysWhereItWas() {
        assertFalse(startsAgain(firstVisible = 8, order = "newest_first", lastOrder = "newest_first"))
    }

    @Test
    fun aShelfWithoutAnOrderNeverStartsAgain() {
        assertFalse(startsAgain(firstVisible = 8, order = null, lastOrder = null))
    }

    @Test
    fun aNewOrderStartsTheShelfAgain() {
        assertTrue(startsAgain(firstVisible = 8, order = "oldest_first", lastOrder = "newest_first"))
        assertFalse(startsAgain(firstVisible = 0, order = "oldest_first", lastOrder = "newest_first"))
    }
}
