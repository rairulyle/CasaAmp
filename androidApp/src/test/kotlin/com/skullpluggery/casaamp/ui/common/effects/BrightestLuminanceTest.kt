package com.skullpluggery.casaamp.ui.common.effects

import kotlin.test.Test
import kotlin.test.assertEquals

class BrightestLuminanceTest {
    private val size = 10

    private fun image(colour: (x: Int, y: Int) -> Int) = IntArray(size * size) { colour(it % size, it / size) }

    @Test
    fun findsTheBrightestPixelInsideTheRegionOnly() {
        val pixels = image { x, y -> if (x < 3 && y >= 7) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        assertEquals(1f, brightestLuminance(pixels, size, size, TextRegion(0f, 0.5f, 0.5f, 1f)), 0.001f)
        assertEquals(0f, brightestLuminance(pixels, size, size, TextRegion(0.5f, 0.5f, 1f, 1f)), 0.001f)
    }

    @Test
    fun weighsChannelsAsTheEyeDoes() {
        val green = image { _, _ -> 0xFF00FF00.toInt() }
        val blue = image { _, _ -> 0xFF0000FF.toInt() }
        val all = TextRegion(0f, 0f, 1f, 1f)
        assertEquals(0.7152f, brightestLuminance(green, size, size, all), 0.001f)
        assertEquals(0.0722f, brightestLuminance(blue, size, size, all), 0.001f)
    }
}
