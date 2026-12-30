package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class PanelFloorTest {
    private fun floor(keyboard: Int, television: Boolean = false) =
        panelFloor(24.dp, WindowInsets(left = 9, top = 9, right = 9, bottom = keyboard), television).run {
            listOf(getLeft(Density(1f), LayoutDirection.Ltr), getTop(Density(1f)), getRight(Density(1f), LayoutDirection.Ltr), getBottom(Density(1f)))
        }

    @Test fun thePanelEndsAboveTheKeyboard() = assertEquals(listOf(0, 0, 0, 200), floor(keyboard = 200))

    @Test fun withoutAKeyboardItKeepsItsMargin() = assertEquals(listOf(0, 0, 0, 24), floor(keyboard = 0))

    @Test fun aTelevisionMovesTheWindowItself() = assertEquals(listOf(0, 0, 0, 24), floor(keyboard = 200, television = true))
}
