package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextShadeTest {
    /* On the 540 dp screen the title block's top is at 297 dp with three lines (55%) and at 335 dp with two (62%). */
    private val highestTitleTop = 297f / 540f

    @Test
    fun keepsAtLeastSixtyPercentBlackFromTheTitleDown() {
        (0..100).map { highestTitleTop + (1 - highestTitleTop) * it / 100f }.forEach {
            assertTrue(textShadeAlpha(it) >= 0.6f, "shade ${textShadeAlpha(it)} at $it")
        }
    }

    @Test
    fun leavesTheTopOfTheCoverUntouchedAndDeepensDownward() {
        assertEquals(0f, textShadeAlpha(0f))
        assertEquals(0f, textShadeAlpha(0.2f))
        val samples = (0..100).map { textShadeAlpha(it / 100f) }
        assertEquals(samples.sorted(), samples)
    }
}
