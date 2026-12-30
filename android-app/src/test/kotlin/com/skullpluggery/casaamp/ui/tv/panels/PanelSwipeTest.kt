package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.runtime.MonotonicFrameClock
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.ui.common.Settling
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

private const val WIDTH = 400f
private const val FAST = 1_000f

@OptIn(ExperimentalCoroutinesApi::class)
class PanelSwipeTest {
    private val swiped = AnchoredDraggableState(false, DraggableAnchors { false at 0f; true at WIDTH })
    private var closed = 0

    /* What the panel's modifier does with a finger: its pulls and then its fling, each once it has the panel to itself. */
    private suspend fun TestScope.swipe(vararg pulls: Float, speed: Float) = withContext(clock()) {
        swiped.anchoredDrag { pulls.forEach { dragTo((swiped.requireOffset() + it).coerceIn(0f, WIDTH)) } }
        swiped.anchoredDrag {
            val by = object : ScrollScope {
                override fun scrollBy(pixels: Float): Float {
                    dragTo((swiped.requireOffset() + pixels).coerceIn(0f, WIDTH))
                    return pixels
                }
            }
            with(Settling(swiped, CasaMotion.panelSettles) { offset, pace -> swipedAway(offset, pace, WIDTH, FAST).also { if (it) closed++ } }) { by.performFling(speed) }
        }
    }

    private fun TestScope.clock() = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(testScheduler.currentTime * 1_000_000)
        }
    }

    @Test fun aLongSwipeOrAFastOneTakesThePanelAway() {
        assertTrue(swipedAway(offset = 130f, speed = 0f, WIDTH, FAST))
        assertTrue(swipedAway(offset = 10f, speed = 1_100f, WIDTH, FAST))
        assertFalse(swipedAway(offset = 110f, speed = 900f, WIDTH, FAST))
    }

    @Test fun aQuickSmallSwipeNeverLeavesThePanelPartway() = runTest {
        swipe(10f, 20f, 15f, speed = 300f)
        assertEquals(0f, swiped.requireOffset())
        assertEquals(0, closed)
    }

    @Test fun aSwipeFarEnoughClosesItOnceAndCarriesItOut() = runTest {
        swipe(100f, 60f, speed = 200f)
        assertEquals(WIDTH, swiped.requireOffset())
        assertEquals(1, closed)
    }

    @Test fun aFingerTakesThePanelOnItsWayBackFromWhereItIs() = runTest {
        launch { swipe(100f, speed = 0f) }
        advanceTimeBy(60)
        val at = swiped.requireOffset()
        assertTrue(at in 1f..99f)
        swipe(5f, speed = 0f)
        advanceUntilIdle()
        assertEquals(0f, swiped.requireOffset())
        assertEquals(0, closed)
    }

    @Test fun openedAgainItStandsInItsPlace() = runTest {
        swipe(200f, speed = 0f)
        swiped.snapTo(false)
        assertEquals(0f, swiped.requireOffset())
    }
}
