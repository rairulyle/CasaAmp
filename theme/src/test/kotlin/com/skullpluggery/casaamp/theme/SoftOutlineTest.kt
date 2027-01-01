package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoftOutlineTest {
    @Test
    fun itIsALittleOfTheTextsOwnColor() {
        val text = Color(0xFFE7E0E8)
        assertEquals(text.copy(alpha = 0.08f), SoftOutline.color(text))
        assertEquals(text.copy(alpha = 0.04f), SoftOutline.color(text, strength = 0.5f))
        assertEquals(0f, SoftOutline.color(text, strength = 0f).alpha)
    }

    @Test
    fun itShowsOnADarkSurfaceAndOnALightOne() {
        val onBlack = SoftOutline.color(oledBlackColors.text).compositeOver(oledBlackColors.surface)
        assertTrue(onBlack.luminance() > oledBlackColors.surface.luminance())
        val onWhite = SoftOutline.color(Color.Black).compositeOver(Color.White)
        assertTrue(onWhite.luminance() < Color.White.luminance())
    }
}
