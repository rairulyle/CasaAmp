package com.skullpluggery.casaamp.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals

class BarArrangementTest {
    private fun touched(width: Int, height: Int, book: Boolean = false) = barArrangement(width.toFloat(), height.toFloat(), television = false, book = book)

    @Test fun aPhoneHeldUprightHasTwoBars() = listOf(320 to 640, 369 to 905, 411 to 914, 599 to 900).forEach { (width, height) ->
        assertEquals(BarArrangement.TWO_AT_BOTTOM, touched(width, height), "$width x $height")
    }

    @Test fun aBigScreenHasOneAtTheBottom() = listOf(600 to 900, 707 to 823, 823 to 707, 999 to 700, 1280 to 800, 800 to 1280).forEach { (width, height) ->
        assertEquals(BarArrangement.ONE_AT_BOTTOM, touched(width, height), "$width x $height")
    }

    @Test fun aLowWindowHasOneAtTheTopWhereARowHoldsEverything() {
        assertEquals(BarArrangement.ONE_AT_TOP, touched(905, 369))
        assertEquals(BarArrangement.ONE_AT_BOTTOM, touched(700, 360))
    }

    @Test fun aTelevisionHasOneAtTheTop() = assertEquals(BarArrangement.ONE_AT_TOP, barArrangement(960f, 540f, television = true, book = false))

    @Test fun aHalfOpenBookKeepsTwo() = listOf(823 to 707, 752 to 835).forEach { (width, height) ->
        assertEquals(BarArrangement.TWO_AT_BOTTOM, touched(width, height, book = true), "$width x $height")
    }

    /* Galaxy Z Fold8: 1248 x 1972 and 2448 x 1848 px at 480 dpi. */
    @Test fun aFold8HasTwoBarsClosedAndOneOnEachSideOfItsFoldAndOneBarOpen() {
        assertEquals(BarArrangement.TWO_AT_BOTTOM, touched(416, 657))
        assertEquals(BarArrangement.TWO_BESIDE_FOLD, touched(816, 616, book = true))
        listOf(657 to 416, 816 to 616, 616 to 816).forEach { (width, height) -> assertEquals(BarArrangement.ONE_AT_BOTTOM, touched(width, height), "$width x $height") }
    }
}
