package com.skullpluggery.casaamp.ui.tv.frame

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class PlayerSheetTest {
    private val fast = 1f

    @Test fun aLongPullOrAFastOneClosesIt() {
        assertTrue(pulledAway(0.31f, speed = 0f, fast))
        assertTrue(pulledAway(0.05f, speed = 1.1f, fast))
        assertFalse(pulledAway(0.2f, speed = 0.5f, fast))
        assertFalse(pulledAway(0f, speed = 5f, fast), "a fling upwards into nothing")
    }

    @Test fun thePageShowsFromTheFirstPull() = runTest {
        val sheet = PlayerSheet(open = true)
        assertTrue(sheet.covers)
        sheet.pull(0.01f)
        assertFalse(sheet.covers)
        assertFalse(sheet.gone)
    }

    @Test fun itStaysWithinTheWindow() = runTest {
        val sheet = PlayerSheet(open = true)
        sheet.pull(-0.5f)
        assertTrue(sheet.covers)
        sheet.pull(3f)
        assertTrue(sheet.offset == 1f)
    }

    @Test fun aPullThatLeavesAsksOnceAndAClosedSheetNoMore() = runTest {
        val sheet = PlayerSheet(open = true)
        var left = 0
        sheet.pull(0.5f)
        sheet.letGo(0f, fast, motion = false) { left++ >= 0 }
        sheet.settle(open = false, motion = false)
        assertTrue(sheet.gone)
        sheet.pull(-0.5f)
        sheet.letGo(2f, fast, motion = false) { left++ >= 0 }
        assertTrue(sheet.gone)
        assertTrue(left == 1)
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
        val sheet = PlayerSheet(open = true)
        sheet.pull(0.6f)
        sheet.letGo(0f, fast, motion = false) { false }
        assertTrue(sheet.covers)
    }

    @Test fun aShortPullSpringsBack() = runTest {
        val sheet = PlayerSheet(open = true)
        sheet.pull(0.1f)
        sheet.letGo(0f, fast, motion = false) { error("closed") }
        assertTrue(sheet.covers)
    }
}
