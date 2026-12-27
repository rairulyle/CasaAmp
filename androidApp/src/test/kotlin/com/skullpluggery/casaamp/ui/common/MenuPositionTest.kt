package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class MenuPositionTest {
    private val window = IntSize(1920, 1080)
    private val menu = IntSize(400, 300)

    private fun position(anchor: IntRect) = menuPosition(anchor, window, menu, gap = 16, margin = IntOffset(96, 54))

    @Test
    fun hangsUnderTheChipWithTheirRightEdgesInLine() =
        assertEquals(IntOffset(1200, 286), position(IntRect(left = 1300, top = 200, right = 1600, bottom = 270)))

    @Test
    fun nearTheBottomItMovesUpOnlyAsFarAsItMust() =
        assertEquals(IntOffset(1200, 726), position(IntRect(left = 1300, top = 800, right = 1600, bottom = 870)))

    @Test
    fun staysInsideTheScreensSides() {
        assertEquals(96, position(IntRect(left = 100, top = 200, right = 300, bottom = 270)).x)
        assertEquals(1424, position(IntRect(left = 1700, top = 200, right = 1900, bottom = 270)).x)
    }
}
