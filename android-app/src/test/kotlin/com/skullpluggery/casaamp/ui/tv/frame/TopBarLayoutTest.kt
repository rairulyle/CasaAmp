package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopBarLayoutTest {
    private val width = 1000
    private val gap = 24

    @Test fun theBarStandsInTheMiddleWhenThereIsRoom() = assertEquals(200, barStart(width, bar = 600, right = 136, gap))

    @Test fun itYieldsToWhatStandsAtTheEndRatherThanBeingCovered() {
        listOf(136 to 700, 330 to 600).forEach { (right, bar) ->
            val start = barStart(width, bar, right, gap)
            assertTrue(start < (width - bar) / 2 && start + bar + gap <= width - right, "$bar beside $right at $start")
        }
    }

    @Test fun itNeverLeavesTheWindow() = assertEquals(0, barStart(width, bar = 900, right = 330, gap))

    @Test fun theCompactPlayerTakesWhatTheDestinationsLeaveWithinItsBounds() {
        assertEquals(300, joinedPlayerWidth(room = 300, least = 240, most = 340))
        assertEquals(240, joinedPlayerWidth(room = 100, least = 240, most = 340))
        assertEquals(340, joinedPlayerWidth(room = 900, least = 240, most = 340))
    }

    @Test fun theBarGivesWayOnlyWhereItAndAFieldDoNotBothFitOverTheKeyboard() {
        fun fits(height: Int, keyboard: Int, television: Boolean = false) = topBarFits(WindowLayout(914.dp, height.dp, television), keyboard.dp, field = 52.dp)
        assertEquals(listOf(false, true, true), listOf(fits(411, 261), fits(411, 0), fits(800, 328)))
        assertTrue(fits(540, 400, television = true))
    }
}
