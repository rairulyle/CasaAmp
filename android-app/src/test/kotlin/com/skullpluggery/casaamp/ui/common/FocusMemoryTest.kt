package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
