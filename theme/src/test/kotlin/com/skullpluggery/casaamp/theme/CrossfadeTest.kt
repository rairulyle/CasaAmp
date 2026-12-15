package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrossfadeTest {
    private class FakeBitmap : ImageBitmap {
        override val width = 1
        override val height = 1
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    @Test
    fun theFirstValueShowsAtOnceEvenWhenACrossfadeIsAsked() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = true)
        assertEquals("a", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade.value)
    }

    @Test
    fun withoutACrossfadeTheNextValueReplacesTheShownOne() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        fade.show("b", crossfade = false)
        assertEquals("b", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade.value)
    }

    @Test
    fun showingTheSameValueAgainChangesNothing() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        fade.show("a", crossfade = true)
        assertEquals("a", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade.value)
    }

    @Test
    fun aClearedCrossfadeShowsTheNextValueAtOnce() = runBlocking {
        val fade = Crossfade<String>()
        fade.show("old", crossfade = false)
        fade.clear()
        assertNull(fade.above)
        fade.show("new", crossfade = true)
        assertEquals("new", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade.value)
    }

    @Test
    fun onlyAnotherArtworkCrossfades() {
        val shown = FakeBitmap()
        assertFalse(isNewArtwork(shown, shown))
        assertTrue(isNewArtwork(FakeBitmap(), shown))
        assertTrue(isNewArtwork(null, shown))
        assertFalse(isNewArtwork(null, null))
    }
}
