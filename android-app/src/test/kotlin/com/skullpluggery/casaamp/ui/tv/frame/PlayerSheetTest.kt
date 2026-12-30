package com.skullpluggery.casaamp.ui.tv.frame

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.skullpluggery.casaamp.theme.CasaMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSheetTest {
    private val fast = 1f
    private val far = 0.1f

    @Test fun aLongPullOrAFastOneClosesIt() {
        assertTrue(pulledAway(0.11f, speed = 0f, fast, far))
        assertTrue(pulledAway(0.05f, speed = 1.1f, fast, far))
        assertFalse(pulledAway(0.09f, speed = 0.5f, fast, far))
        assertFalse(pulledAway(0f, speed = 5f, fast, far), "a fling into nothing")
        assertFalse(pulledAway(0.5f, speed = -1.1f, fast, far), "flung back")
    }

    @Test fun thePageShowsFromTheFirstPull() = runTest {
        val sheet = PlayerSheet(open = true, this)
        assertTrue(sheet.covers)
        sheet.pull(0.01f)
        assertFalse(sheet.covers)
        assertFalse(sheet.gone)
    }

    @Test fun itStaysWithinTheWindow() = runTest {
        val sheet = PlayerSheet(open = true, this)
        sheet.pull(-0.5f)
        assertTrue(sheet.covers)
        sheet.pull(3f)
        assertTrue(sheet.offset == 1f)
    }

    @Test fun aPullThatLeavesAsksOnceAndAClosedSheetNoMore() = runTest {
        val sheet = PlayerSheet(open = true, this)
        var left = 0
        sheet.pull(0.5f)
        sheet.letGo(0f, fast, far, motion = false) { left++ >= 0 }
        sheet.settle(open = false, motion = false)
        assertTrue(sheet.gone)
        sheet.pull(-0.5f)
        sheet.letGo(2f, fast, far, motion = false) { left++ >= 0 }
        assertTrue(sheet.gone)
        assertTrue(left == 1)
    }

    private val bar = Rect(20f, 800f, 380f, 856f)
    private val window = Size(400f, 900f)

    private suspend fun CoroutineScope.sheetOver(place: Rect?, open: Boolean) = PlayerSheet(open, this).apply {
        compact = place?.let { CompactPlace(it, it, Color.Black, emptyList(), picture = null) }
        settle(!open, motion = false)
    }

    @Test fun itMovesOutOfTheCompactPlayerWhereThereIsOne() = runTest {
        listOf(true, false).forEach { open ->
            assertEquals(bar, sheetOver(bar, open).from)
            assertNull(sheetOver(null, open).from, "whole, as nothing shows it on the page")
        }
    }

    @Test fun aFingerPullsItAllTheWayToACompactPlayerAtTheBottomOnly() = runTest {
        val topBar = Rect(20f, 10f, 200f, 66f)
        val sheet = sheetOver(bar, open = false)
        assertEquals(800f, sheet.way(900f))
        sheet.taken(900f)
        assertEquals(bar, sheet.from)
        val under = sheetOver(topBar, open = false)
        assertEquals(900f, under.way(900f))
        under.taken(900f)
        assertNull(under.from)
    }

    @Test fun itGrowsOutOfTheCompactPlayerAndFillsTheWindow() {
        assertEquals(bar, grownFrom(bar, window, open = 0f))
        assertEquals(Rect(0f, 0f, 400f, 900f), grownFrom(bar, window, open = 1f))
        val tops = List(11) { grownFrom(bar, window, open = it / 10f).top }
        assertEquals(tops.sortedDescending(), tops)
    }

    @Test fun theCompactPlayersWordsAreGoneBeforeThePlayerIsThere() {
        assertEquals(1f, comeBy(CasaMotion.COMPACT_GONE_BY, CasaMotion.COMPACT_GONE_BY))
        assertTrue(comeBy(CasaMotion.COMPACT_GONE_BY, CasaMotion.PLAYER_THERE_BY) < 1f)
        listOf(true, false).forEach { lands ->
            assertEquals(1f, flyingCoverAlpha(0f, lands))
            assertEquals(0f, flyingCoverAlpha(1f, lands))
        }
    }

    @Test fun theFlyingCoverLandsOnThePlayersOwnBeforeItIsGone() {
        val cover = Rect(26f, 806f, 70f, 850f)
        val target = Rect(0f, 0f, 400f, 540f)
        assertEquals(cover, flyingCover(cover, bar, target, window, open = 0f))
        listOf(CasaMotion.PLAYER_THERE_BY, 0.6f, 1f).forEach { open ->
            assertEquals(target.translate(0f, grownFrom(bar, window, open).top), flyingCover(cover, bar, target, window, open))
        }
        assertEquals(1f, flyingCoverAlpha(CasaMotion.PLAYER_THERE_BY, landsOnCover = true))
        assertEquals(0f, flyingCoverAlpha(CasaMotion.PLAYER_THERE_BY, landsOnCover = false))
    }

    @Test fun aSheetLetGoIsAsQuickAsTheFingerWithinItsBounds() {
        assertEquals(CasaMotion.SHEET_PACE, sheetPace(distance = 1f, speed = 0f))
        assertEquals(CasaMotion.SHEET_PACE, sheetPace(distance = 1f, speed = -30f), "away from its place")
        assertEquals(20f, sheetPace(distance = -0.5f, speed = -10f))
        assertEquals(CasaMotion.SHEET_FASTEST_PACE, sheetPace(distance = 0.01f, speed = 10f))
    }

    @Test fun aLongPullOnTheCompactPlayerOpensItAndAShortOneDoesNot() = runTest {
        val sheet = PlayerSheet(open = false, this)
        var opened = 0
        sheet.pullOut(-0.05f)
        assertFalse(sheet.gone)
        sheet.letGoOut(0f, fast, far, motion = false) { opened++ }
        assertTrue(sheet.gone)
        sheet.pullOut(-0.2f)
        sheet.letGoOut(0f, fast, far, motion = false) { opened++ }
        assertEquals(1, opened)
        sheet.settle(open = true, motion = false)
        assertTrue(sheet.covers)
    }

    @Test fun itsEdgeComesWithTheFirstPullAndIsNotThereWhenItFillsTheWindow() {
        assertEquals(0f, sheetEdge(0f))
        assertTrue(sheetEdge(0.02f) > 0f)
        listOf(0.08f, 0.5f, 1f).forEach { assertEquals(1f, sheetEdge(it)) }
    }

    @Test fun thePageUnderItIsAsItWasOnceTheSheetIsGone() {
        assertEquals(0f, pageDim(1f))
        assertTrue(pageDim(0.1f) > pageDim(0.5f))
    }

    @Test fun backClosesItFromTheMomentItIsAskedFor() {
        val pressed = mutableListOf<String>()
        val dispatcher = OnBackPressedDispatcher { pressed += "left the app" }
        fun handler(name: String) = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { pressed += name }
        }
        dispatcher.addCallback(handler("page"))
        val opening = OpeningBack(dispatcher) { pressed += "closed" }
        opening.take()
        dispatcher.onBackPressed()
        dispatcher.onBackPressed()
        assertEquals(listOf("closed", "page"), pressed)
        pressed.clear()

        opening.take()
        val player = handler("player").also(dispatcher::addCallback)
        dispatcher.onBackPressed()
        player.remove()
        opening.leave()
        dispatcher.onBackPressed()
        assertEquals(listOf("player", "page"), pressed)
    }

    @Test fun aLongPullSpringsBackWhereItMayNotLeave() = runTest {
        val sheet = PlayerSheet(open = true, this)
        sheet.pull(0.6f)
        sheet.letGo(0f, fast, far, motion = false) { false }
        assertTrue(sheet.covers)
    }

    @Test fun aShortPullSpringsBack() = runTest {
        val sheet = PlayerSheet(open = true, this)
        sheet.pull(0.09f)
        sheet.letGo(0f, fast, far, motion = false) { error("closed") }
        assertTrue(sheet.covers)
    }

    private fun TestScope.moving() = PlayerSheet(open = true, CoroutineScope(coroutineContext + object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(currentTime * 1_000_000)
        }
    }))

    @Test fun theLastPullsOfAQuickGestureNeverStopItOnItsWayBack() = runTest {
        val sheet = moving()
        repeat(5) { gesture ->
            sheet.taken(900f)
            repeat(3) { sheet.inTurn { pull(0.01f) } }
            assertEquals(0.03f, sheet.offset, 1e-4f, "gesture $gesture")
            sheet.inTurn { letGo(0f, fast, far, motion = true) { error("closed") } }
            advanceUntilIdle()
            assertTrue(sheet.covers, "left at ${sheet.offset} after gesture $gesture")
        }
    }

    @Test fun pullsThatCatchItOnItsWayStillEndWithItWholeInPlace() = runTest {
        val sheet = moving()
        repeat(8) { gesture ->
            sheet.taken(900f)
            repeat(3) { sheet.inTurn { pull(0.02f) } }
            sheet.inTurn { letGo(0f, fast, far, motion = true) { false } }
            advanceTimeBy(20L + gesture * 16)
        }
        advanceUntilIdle()
        assertTrue(sheet.covers, "left at ${sheet.offset}")
    }

    @Test fun itGoesBackWhenWhatTheFingerHeldIsGone() = runTest {
        val sheet = moving()
        sheet.taken(900f)
        sheet.inTurn { pull(0.03f) }
        sheet.inTurn { dropped(motion = true) }
        advanceUntilIdle()
        assertTrue(sheet.covers)
    }
}
