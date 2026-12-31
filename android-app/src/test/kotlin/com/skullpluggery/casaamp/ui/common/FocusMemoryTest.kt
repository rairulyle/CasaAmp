package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FocusMemoryTest {
    private val memory = FocusMemory(mutableStateOf(null))

    private fun saved() = memory.savedKey { true }

    @Test fun focusComesBackToWhatWasOpened() {
        memory.focused("shelf")
        memory.opened("title:shelf")
        memory.left()
        assertEquals("title:shelf", saved())
    }

    @Test fun focusThatLeftComesBackToWhereItWasLast() {
        memory.opened("title:shelf")
        memory.focused("shelf")
        memory.left()
        assertEquals("shelf", saved())
    }

    private fun listed(vararg keys: String) = memory.follow(keys.toList())

    @Test fun focusGoesToWhatTakesThePlaceOfAChildThatIsGone() {
        listed("a", "b", "c")
        memory.holdsFocus = true
        memory.focused("b")
        assertNull(listed("new", "a", "b", "c"), "it is still there")
        assertEquals("c", listed("new", "a", "c"))
        assertEquals("a", listed("new", "a"), "the last one")
        assertNull(listed(), "nothing takes it")
    }

    @Test fun aListThatHasNoFocusTakesNoneAndComesBackToTheSamePlace() {
        listed("a", "b", "c")
        memory.opened("b")
        assertNull(listed("a", "c"))
        assertEquals("c", saved())
    }

    @Test fun aListThatWasLeftAndIsShownAgainStillKnowsThePlace() {
        val key = mutableStateOf<String?>(null)
        val place = mutableIntStateOf(0)
        FocusMemory(key, place).apply { follow(listOf("a", "b", "c")) }.opened("b")
        val again = FocusMemory(key, place)
        assertNull(again.follow(emptyList()), "not known yet")
        again.follow(listOf("a", "c"))
        assertEquals("c", again.savedKey { true })
    }
}
