package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals

class SideButtonsScaleTest {
    @Test
    fun aStackThatFitsIsNotScaled() {
        assertEquals(1f, sideButtonsScale(contentHeight = 200, available = 200))
        assertEquals(1f, sideButtonsScale(contentHeight = 200, available = 400))
    }

    @Test
    fun aShortSpaceShrinksTheStackToFit() = assertEquals(0.9f, sideButtonsScale(contentHeight = 200, available = 180))

    @Test
    fun theStackNeverShrinksBelowAFortyDpButton() =
        assertEquals(40f / 52f, sideButtonsScale(contentHeight = 200, available = 50))
}
