package com.skullpluggery.casaamp.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class BakeCacheTest {
    private val screen = Size(1044f, 842f)

    @Test
    fun anImageIsBakedOnceForTheSameSizeAndLook() {
        val cache = BakeCache<String>()
        val look = "vinyl"
        var bakes = 0
        repeat(100) { assertEquals("image", cache.get(screen, look) { bakes++; "image" }) }
        assertEquals(1, bakes)
    }

    @Test
    fun anImageIsBakedAgainOnlyWhenItsSizeOrLookChanges() {
        val cache = BakeCache<String>()
        cache.get(screen, "vinyl") { "first" }
        assertEquals("second", cache.get(Size(522f, 421f), "vinyl") { "second" })
        assertEquals("third", cache.get(Size(522f, 421f), "dynamic") { "third" })
        assertEquals("third", cache.get(Size(522f, 421f), "dynamic") { "fourth" })
    }

    @Test
    fun aBakedDrawingIsKeyedByItsLookNotByTheDrawingItself() {
        val look = "vinyl"
        val playing = Modifier.baked(key = look) { drawCircle(androidx.compose.ui.graphics.Color.Red) }
        val paused = Modifier.baked(key = look) { drawCircle(androidx.compose.ui.graphics.Color.Blue) }
        assertEquals(playing, paused)
        assertNotEquals(playing, Modifier.baked(key = "dynamic") {})
        assertNotEquals(playing, Modifier.baked(key = look, alpha = 0.5f) {})
    }
}
