package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class PanelFloorTest {
    private fun floor(keyboard: Int, television: Boolean = false) =
        panelFloor(24.dp, WindowInsets(left = 9, top = 9, right = 9, bottom = keyboard), television).run {
            listOf(getLeft(Density(1f), LayoutDirection.Ltr), getTop(Density(1f)), getRight(Density(1f), LayoutDirection.Ltr), getBottom(Density(1f)))
        }

    @Test fun thePanelEndsAboveTheKeyboard() = assertEquals(listOf(0, 0, 0, 200), floor(keyboard = 200))

    @Test fun withoutAKeyboardItKeepsItsMargin() = assertEquals(listOf(0, 0, 0, 24), floor(keyboard = 0))

    @Test fun theTitleGivesWayToTheKeyboardOnlyInALowWindow() {
        val sideways = WindowLayout(914.dp, 411.dp, television = false)
        val upright = WindowLayout(411.dp, 914.dp, television = false)
        val television = WindowLayout(960.dp, 540.dp, television = true)
        assertEquals(listOf(false, true, true), listOf(sideways, upright, television).map { it.panelTitleShown(keyboard = true) })
        assertEquals(true, sideways.panelTitleShown(keyboard = false))
    }

    @Test fun aTelevisionMovesTheWindowItself() = assertEquals(listOf(0, 0, 0, 24), floor(keyboard = 200, television = true))
}
