package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenListFocusTest {
    @Test
    fun closesOnlyAfterFocusWasInsideAndLeft() {
        assertFalse(closesOnFocusChange(hadFocus = false, hasFocus = false))
        assertFalse(closesOnFocusChange(hadFocus = false, hasFocus = true))
        assertFalse(closesOnFocusChange(hadFocus = true, hasFocus = true))
        assertTrue(closesOnFocusChange(hadFocus = true, hasFocus = false))
    }
}
