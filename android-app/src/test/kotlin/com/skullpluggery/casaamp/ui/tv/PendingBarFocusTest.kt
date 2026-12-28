package com.skullpluggery.casaamp.ui.tv

import com.skullpluggery.casaamp.ui.tv.frame.BarItem
import com.skullpluggery.casaamp.ui.tv.frame.FrameState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PendingBarFocusTest {
    private val frame = FrameState().apply { pendingBarFocus = BarItem.Library }

    @Test
    fun aSectionTappedByTouchLeavesNoFocusForALaterScreen() {
        frame.dropBarFocus(touch = true)
        assertNull(frame.takePendingBarFocus())
    }

    @Test
    fun aSectionChosenByKeysKeepsItsFocus() {
        frame.dropBarFocus(touch = false)
        assertEquals(BarItem.Library, frame.takePendingBarFocus())
    }
}
