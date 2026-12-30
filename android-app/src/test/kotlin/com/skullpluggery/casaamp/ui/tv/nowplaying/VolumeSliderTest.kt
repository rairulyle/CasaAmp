package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VolumeSliderTest {
    @Test
    fun leftAndRightMoveTheLevelAndEveryOtherKeyLeavesOrMutes() {
        assertEquals(-5, volumeKeyStep(Key.DirectionLeft))
        assertEquals(5, volumeKeyStep(Key.DirectionRight))
        listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Back).forEach { assertNull(volumeKeyStep(it)) }
    }
}
