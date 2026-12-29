package com.skullpluggery.casaamp.ui.tv.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TabRowTest {
    @Test
    fun leftFromTheFirstControlGoesToTheChosenTab() {
        assertEquals(TabRowStop.ChosenTab, leftOf(TabRowStop.Jump, hasLetters = true, controlsBelow = false))
        assertEquals(TabRowStop.ChosenTab, leftOf(TabRowStop.Liked, hasLetters = false, controlsBelow = false))
    }

    @Test
    fun leftFromTheHeartGoesToTheLettersBesideIt() {
        assertNull(leftOf(TabRowStop.Liked, hasLetters = true, controlsBelow = false))
    }

    @Test
    fun rightFromTheLastTabGoesToTheFirstControl() {
        assertEquals(TabRowStop.Jump, rightOfLastTab(hasLetters = true, browseOffered = false, controlsBelow = false))
        assertEquals(TabRowStop.Liked, rightOfLastTab(hasLetters = false, browseOffered = false, controlsBelow = false))
    }

    @Test
    fun browseIsTheLastTabAndHasNoControlsBesideIt() {
        assertNull(rightOfLastTab(hasLetters = true, browseOffered = true, controlsBelow = false))
        assertNull(rightOfLastTab(hasLetters = false, browseOffered = true, controlsBelow = false))
    }

    @Test
    fun controlsUnderTheTabsAreNoPartOfTheirRow() {
        assertNull(leftOf(TabRowStop.Jump, hasLetters = true, controlsBelow = true))
        assertNull(leftOf(TabRowStop.Liked, hasLetters = false, controlsBelow = true))
        assertNull(rightOfLastTab(hasLetters = true, browseOffered = false, controlsBelow = true))
    }
}
