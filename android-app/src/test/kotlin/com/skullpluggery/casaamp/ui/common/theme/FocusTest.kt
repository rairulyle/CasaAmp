package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import kotlin.test.Test
import kotlin.test.assertEquals

class FocusTest {
    private val ring = Border(BorderStroke(3.dp, Color.White))
    private val edge = Border(BorderStroke(1.dp, Color.Gray))

    @Test fun theOkKeyKeepsTheRingWhileItPresses() = assertEquals(ring, pressedBorder(touch = false, resting = edge, ring = ring))

    @Test fun aFingerNeverShowsTheRing() {
        assertEquals(edge, pressedBorder(touch = true, resting = edge, ring = ring))
        assertEquals(Border.None, pressedBorder(touch = true, resting = Border.None, ring = ring))
    }

    @Test fun onlyAFingerPressesAPictureIn() {
        assertEquals(1f, picturePressedScale(touch = false))
        assertEquals(0.96f, picturePressedScale(touch = true))
    }
}
