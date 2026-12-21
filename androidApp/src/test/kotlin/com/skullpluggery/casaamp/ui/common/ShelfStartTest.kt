package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShelfStartTest {
    @Test
    fun aShelfRestoredWithTheOrderItHadStaysWhereItWas() {
        assertFalse(startsAgain(firstVisible = 8, order = "newest_first", lastOrder = "newest_first"))
        assertFalse(isNewOrder(order = "newest_first", lastOrder = "newest_first"))
    }

    @Test
    fun aShelfWithoutAnOrderNeverStartsAgain() {
        assertFalse(startsAgain(firstVisible = 8, order = null, lastOrder = null))
        assertFalse(isNewOrder(order = null, lastOrder = "newest_first"))
    }

    @Test
    fun aNewOrderStartsTheShelfAgain() {
        assertTrue(startsAgain(firstVisible = 8, order = "oldest_first", lastOrder = "newest_first"))
        assertFalse(startsAgain(firstVisible = 0, order = "oldest_first", lastOrder = "newest_first"))
        assertTrue(isNewOrder(order = "oldest_first", lastOrder = "newest_first"))
    }

    @Test
    fun aForgottenMemoryRestoresNothing() {
        val memory = FocusMemory(mutableStateOf(null))
        memory.opened("card:3")
        assertEquals("card:3", memory.savedKey { true })
        memory.forget()
        assertNull(memory.savedKey { true })
        memory.left()
        assertNull(memory.savedKey { true })
    }
}
