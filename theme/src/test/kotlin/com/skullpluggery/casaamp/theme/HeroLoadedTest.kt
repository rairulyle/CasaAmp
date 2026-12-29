package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class Picture : ImageBitmap {
    override val width = 1
    override val height = 1
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha = true
    override val config = ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
    override fun prepareToDraw() = Unit
}

private object NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class HeroLoadedTest {
    private val images = Crossfade<HeroImage>(fadeOut = true)
    private val loaded = mutableStateMapOf<String, ImageBitmap>()
    private var target by mutableStateOf<String?>(null)
    private var shown by mutableStateOf<String?>(null)

    private fun TestScope.compose(content: @Composable () -> Unit) {
        val frames = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(16)
                return onFrame(currentTime * 1_000_000)
            }
        }
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(frames) { recomposer.runRecomposeAndApplyChanges() }
        Composition(NoNodes, recomposer).setContent(content)
        frame()
    }

    private fun TestScope.frame() {
        Snapshot.sendApplyNotifications()
        advanceTimeBy(40)
    }

    /* Library opened from a Home that already showed the playing track in a hero of its own: only the image is new. */
    @Test
    fun anImageThatLoadsAfterItsUrlIsShownDrawsAtOnce() = runTest {
        target = "a"
        shown = "a"
        compose { HeroLoaded(images, loaded, target, shown, motion = true) }
        assertEquals(0f, strengthOf("a"))
        loaded["a"] = Picture()
        frame()
        assertEquals("a", images.above?.url)
    }

    private fun strengthOf(url: String): Float {
        var strength = 0f
        images.forEachShown { hero, alpha -> if (hero.url == url) strength += alpha }
        return strength
    }

    private fun TestScope.showing(first: String) {
        target = first
        shown = first
        loaded[first] = Picture()
        compose {
            HeroLoaded(images, loaded, target, shown, motion = true)
            RunCrossfade(images)
        }
        advanceTimeBy(1_000)
        assertEquals(1f, strengthOf(first))
    }

    /* Down past an item with artwork to one without, and up again to the shelf's title before the first has faded out. */
    @Test
    fun aPassedPictureNeverComesBackUnderTheNextItem() = runTest {
        showing("passed")
        target = null
        shown = null
        frame()
        advanceTimeBy(250)
        var strength = strengthOf("passed")
        assertTrue(strength in 0.05f..0.95f, "$strength")
        target = "playing"
        loaded["playing"] = Picture()
        shown = "playing"
        repeat(60) {
            frame()
            assertTrue(strengthOf("passed") <= strength + 1e-4f, "${strengthOf("passed")} after $strength")
            strength = strengthOf("passed")
        }
        assertEquals(0f to 1f, strength to strengthOf("playing"))
    }

    @Test
    fun aLatePictureOfAnItemNoLongerShownIsNeverDrawn() = runTest {
        showing("first")
        listOf(null, "third").forEach { next ->
            target = "passed"
            frame()
            target = next
            shown = next
            frame()
            loaded["passed"] = Picture()
            repeat(30) {
                frame()
                assertEquals(0f, strengthOf("passed"))
            }
            assertEquals(0f, strengthOf("first"))
        }
    }

    /* A television loads the focused item ahead, and changes the picture with the name. */
    @Test
    fun anImageLoadedAheadWaitsForItsUrlToBeShown() = runTest {
        target = "a"
        shown = "a"
        loaded["a"] = Picture()
        compose {
            HeroLoaded(images, loaded, target, shown, motion = true)
            RunCrossfade(images)
        }
        advanceTimeBy(1_000)
        target = "b"
        loaded["b"] = Picture()
        frame()
        assertEquals("a", images.above?.url)
        shown = "b"
        frame()
        assertEquals("b" to "a", images.above?.url to images.below?.url)
        assertEquals(setOf("a", "b"), loaded.keys.toSet())
    }
}
