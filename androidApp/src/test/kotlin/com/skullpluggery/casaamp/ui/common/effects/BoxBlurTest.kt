package com.skullpluggery.casaamp.ui.common.effects

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoxBlurTest {
    private fun channel(argb: Int, shift: Int) = (argb ushr shift) and 0xFF

    @Test
    fun leavesAFlatImageAsItIs() {
        val flat = IntArray(16 * 16) { 0xFF336699.toInt() }
        assertEquals(flat.toList(), boxBlur(flat, 16, 16, 3).toList())
    }

    @Test
    fun spreadsABrightPixelEvenlyAroundIt() {
        val size = 9
        val pixels = IntArray(size * size) { 0xFF000000.toInt() }
        pixels[4 * size + 4] = 0xFFFFFFFF.toInt()
        val blurred = boxBlur(pixels, size, size, 1)
        val at = { x: Int, y: Int -> channel(blurred[y * size + x], 16) }
        assertEquals(28, at(4, 4))
        assertEquals(at(3, 4), at(5, 4))
        assertEquals(at(4, 3), at(4, 5))
        assertEquals(at(3, 3), at(5, 5))
        assertEquals(0, at(1, 4))
        assertEquals(0xFF, channel(blurred[0], 24))
    }

    @Test
    fun keepsEdgesFromDarkeningByRepeatingTheEdgePixel() {
        val pixels = IntArray(8 * 8) { if (it % 8 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        val blurred = boxBlur(pixels, 8, 8, 2)
        assertTrue(channel(blurred[0], 8) > channel(blurred[1], 8))
        assertEquals(channel(blurred[0], 8), channel(blurred[7 * 8], 8))
    }
}
