package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CrossfadeTest {
    /* Frames every 16 ms of the test's virtual time, so an animation runs as the clock is advanced. */
    private fun TestScope.frames() = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(currentTime * 1_000_000)
        }
    }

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

    private fun TestScope.cutShortAfter(millis: Long): Crossfade<String> {
        val fade = Crossfade<String>()
        backgroundScope.launch { fade.show("a", crossfade = false) }
        runCurrent()
        val showing = launch(frames()) { fade.show("b", crossfade = true) }
        advanceTimeBy(millis)
        showing.cancel()
        runCurrent()
        return fade
    }

    @Test
    fun aCrossfadeCutShortLeavesOneValueAtFullStrength() = runTest {
        val late = cutShortAfter(450)
        assertEquals("b", late.above)
        assertNull(late.below)
        assertEquals(1f, late.fade.value)
        val early = cutShortAfter(100)
        assertEquals("a", early.above)
        assertNull(early.below)
        assertEquals(1f, early.fade.value)
    }

    @Test
    fun theCrossfadeThatTookOverIsNotCutByTheOneItReplaced() = runTest {
        val fade = Crossfade<String>()
        fade.show("a", crossfade = false)
        val first = launch(frames()) { fade.show("b", crossfade = true) }
        advanceTimeBy(400)
        val second = launch(frames()) { fade.show("c", crossfade = true) }
        runCurrent()
        first.cancel()
        runCurrent()
        assertEquals("c", fade.above)
        assertTrue(fade.fade.value < 1f, "still fading: ${fade.fade.value}")
        advanceTimeBy(1_000)
        assertEquals("c", fade.above)
        assertNull(fade.below)
        assertEquals(1f, fade.fade.value)
        second.join()
    }
}
