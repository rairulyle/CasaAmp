package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PressWatchTest {
    private val watch = PressWatch()

    @Test fun aShortPressIsAClickOnRelease() {
        assertNull(watch.down(repeat = 0))
        assertEquals(PressEnd.Click, watch.up())
        assertNull(watch.up())
    }

    @Test fun aHeldPressIsOneHoldAndNoClick() {
        assertNull(watch.down(repeat = 0))
        assertEquals(PressEnd.Hold, watch.down(repeat = 1))
        assertNull(watch.down(repeat = 2))
        assertNull(watch.up())
    }

    @Test fun aHoldWhoseReleaseWentElsewhereLeavesTheNextClickAlone() {
        watch.down(repeat = 0)
        watch.down(repeat = 1)
        watch.down(repeat = 0)
        assertEquals(PressEnd.Click, watch.up())
    }

    @Test fun theRestOfAPressFromElsewhereIsNothing() {
        assertNull(watch.down(repeat = 5))
        assertNull(watch.up())
    }
}
