package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import com.skullpluggery.casaamp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsTimingTest {
    private val timing = TimingState()

    @Test
    fun itOpensAndClosesByTheSameButton() {
        assertFalse(timing.open)
        timing.toggle()
        assertTrue(timing.open)
        timing.toggle()
        assertFalse(timing.open)
    }

    @Test
    fun aPressBesideItClosesItAndOneOnItDoesNot() {
        timing.toggle()
        timing.pressed()
        timing.pressedAnywhere()
        assertTrue(timing.open)
        timing.pressedAnywhere()
        assertFalse(timing.open)
    }

    private fun TestScope.notified() {
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun itClosesOnceItIsLeftAlone() = runTest {
        backgroundScope.launch { timing.closesUnused(5_000) }
        timing.toggle()
        notified()
        advanceTimeBy(4_000)
        timing.used()
        notified()
        advanceTimeBy(4_000)
        assertTrue(timing.open)
        advanceTimeBy(1_100)
        assertFalse(timing.open)
    }

    @Test
    fun leftIsEarlierAndRightLaterAndEveryOtherKeyIsNotItsOwn() {
        assertEquals(false, timingKeyLater(Key.DirectionLeft))
        assertEquals(true, timingKeyLater(Key.DirectionRight))
        listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Back).forEach { assertNull(timingKeyLater(it)) }
    }

    @Test
    fun theShiftHasItsSignAndNoneAtZero() {
        assertNull(shiftText(0))
        shiftText(500)!!.run { assertEquals(Triple(R.string.lyrics_shift_plus, R.string.lyrics_shift_later, 0.5f), Triple(value, spoken, seconds)) }
        shiftText(-10_000)!!.run { assertEquals(Triple(R.string.lyrics_shift_minus, R.string.lyrics_shift_earlier, 10f), Triple(value, spoken, seconds)) }
    }
}
