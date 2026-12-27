package com.skullpluggery.casaamp.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalCoroutinesApi::class)
class BakeCacheTest {
    private val screen = Size(1044f, 842f)
    private var changes = 0

    private fun TestScope.cache() = BakeCache<String>(scope = { backgroundScope }, changed = { changes++ }, worker = StandardTestDispatcher(testScheduler))

    @Test
    fun anImageIsBakedOnceForTheSameSizeAndLook() = runTest {
        val cache = cache()
        val look = "vinyl"
        var bakes = 0
        repeat(100) { assertEquals("image", cache.get(screen, look) { bakes++; "image" }) }
        assertEquals(1, bakes)
    }

    @Test
    fun aNewSizeIsBakedAtOnce() = runTest {
        val cache = cache()
        cache.get(screen, "vinyl") { "first" }
        assertEquals("second", cache.get(Size(522f, 421f), "vinyl") { "second" })
        assertEquals(0, changes)
    }

    @Test
    fun theOldImageStaysUntilTheNewLookIsBaked() = runTest {
        val cache = cache()
        cache.get(screen, "red") { "red image" }
        var bakes = 0
        repeat(3) { assertEquals("red image", cache.get(screen, "blue") { bakes++; "blue image" }) }
        assertEquals(0, bakes)
        runCurrent()
        assertEquals(1, bakes)
        assertEquals(1, changes)
        assertEquals("blue image", cache.get(screen, "blue") { "never" })
    }

    @Test
    fun onlyTheLastOfSeveralQuickLooksIsShown() = runTest {
        val cache = cache()
        cache.get(screen, "red") { "red image" }
        cache.get(screen, "blue") { "blue image" }
        cache.get(screen, "green") { "green image" }
        runCurrent()
        assertEquals("green image", cache.get(screen, "green") { "never" })
        cache.get(screen, "blue") { "blue image" }
        cache.get(screen, "green") { "never" }
        runCurrent()
        assertEquals("green image", cache.get(screen, "green") { "never" })
        assertEquals(1, changes)
    }

    @Test
    fun aNewSizeReplacesALookStillBeingBaked() = runTest {
        val cache = cache()
        val smaller = Size(522f, 421f)
        cache.get(screen, "red") { "red image" }
        cache.get(screen, "blue") { "large blue image" }
        assertEquals("small blue image", cache.get(smaller, "blue") { "small blue image" })
        runCurrent()
        assertEquals("small blue image", cache.get(smaller, "blue") { "never" })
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
