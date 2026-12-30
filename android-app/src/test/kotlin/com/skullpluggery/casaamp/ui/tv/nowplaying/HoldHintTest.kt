package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class HoldHintTest {
    private val free = MutableStateFlow(true)
    private var shows = false
    private var hinted = 0

    private fun TestScope.hinting(due: Boolean = true) = backgroundScope.launch { showHintOnce(free, { due && hinted == 0 }, { shows = it }, { hinted++ }) }

    @Test fun itShowsOnceAfterAWhile() = runTest {
        hinting()
        advanceTimeBy(hintAfter)
        assertFalse(shows)
        advanceTimeBy(100)
        assertTrue(shows)
        advanceTimeBy(hintFor)
        assertFalse(shows)
        assertEquals(1, hinted)
    }

    @Test fun aMessageTakesItsPlaceAndItReturnsAfterThat() = runTest {
        hinting()
        advanceTimeBy(hintAfter + hintFor / 2)
        free.value = false
        advanceTimeBy(100)
        assertFalse(shows)
        assertEquals(0, hinted, "not read yet")
        advanceTimeBy(hintAfter * 3)
        assertFalse(shows)
        free.value = true
        advanceTimeBy(hintAfter + hintFor / 2)
        assertTrue(shows)
    }

    @Test fun itShowsNoMoreOnceItHasBeenRead() = runTest {
        hinting(due = false)
        advanceTimeBy(hintAfter * 3)
        assertFalse(shows)
        assertEquals(0, hinted)
    }
}
