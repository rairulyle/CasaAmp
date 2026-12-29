package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerButtonsTest {
    private val track = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
    private val spoken = PlayerAction.entries
    private val phone = touched(411.dp, 914.dp)
    private val sideways = touched(914.dp, 411.dp)
    private val unfolded = touched(707.dp, 823.dp)
    private val low = touched(823.dp, 345.dp)

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    private fun vinyl(layout: WindowLayout, actions: List<PlayerAction> = track) = primaryPlace(NowPlayingLook.VINYL, actions, layout)

    @Test fun theCoverLookHasItsTransportInARow() {
        listOf(phone, sideways, unfolded, low).forEach { assertEquals(PrimaryPlace.Row, primaryPlace(NowPlayingLook.COVER, track, it), "$it") }
    }

    @Test fun theVinylLookStacksPillsWhereTheyFit() {
        assertEquals(PrimaryPlace.Stack, vinyl(phone))
        assertEquals(PrimaryPlace.StackBeside, vinyl(unfolded))
        assertEquals(PrimaryPlace.StackBeside, vinyl(sideways))
        assertEquals(PrimaryPlace.StackBeside, vinyl(touched(823.dp, 707.dp).copy(hinge = Hinge(upright = true, start = 408.dp, end = 415.dp))))
        assertEquals(PrimaryPlace.Row, vinyl(low), "too low for four pills over the bar")
    }

    @Test fun theTurntableMakesRoomForThePillsAndKeepsItsArmClearOfThem() {
        listOf(phone, phone.withLyricsCard()).flatMap { listOf(it, it.copy(fontScale = 1.3f)) }.forEach { layout ->
            val art = assertNotNull(layout.artOverPills, "$layout")
            val pillsTop = layout.roomAboveTitle - stackGap - stackHeight(4)
            assertTrue(pillsTop >= art * 0.79f, "$art over $pillsTop in $layout")
            assertEquals(PrimaryPlace.Stack, vinyl(layout))
        }
        assertNull(unfolded.artOverPills)
    }

    @Test fun theSkipsOfSpokenItemsStandInARow() {
        listOf(phone, sideways, unfolded).forEach { assertEquals(PrimaryPlace.Row, vinyl(it, spoken), "$it") }
    }

    @Test fun aRowKeepsEveryButtonLargeEnoughAndInside() {
        listOf(290.dp, 321.dp, 363.dp, 660.dp).forEach { width ->
            listOf(1, 3, 5).forEach { count ->
                val sizes = rowSizes(width, count, button = 64.dp)
                assertTrue(sizes.button >= TouchTarget, "$width $count")
                assertTrue(sizes.button * count + sizes.gap * (count - 1) <= width, "$width $count")
            }
        }
    }

    @Test fun theMenuStandsAboveWhatOpenedItElseUnderItElseOverIt() {
        assertEquals(300, moreMenuTop(anchorTop = 710, anchorBottom = 750, height = 400, top = 20, bottom = 900, gap = 10))
        assertEquals(110, moreMenuTop(anchorTop = 60, anchorBottom = 100, height = 400, top = 20, bottom = 900, gap = 10))
        assertEquals(20, moreMenuTop(anchorTop = 200, anchorBottom = 240, height = 360, top = 20, bottom = 390, gap = 10))
        assertEquals(20, moreMenuTop(anchorTop = 200, anchorBottom = 240, height = 370, top = 20, bottom = 390, gap = 10))
    }

    @Test fun whatShowsItsNewStateInPlaceKeepsTheMenuOpen() {
        assertEquals(listOf(MoreAction.SHUFFLE, MoreAction.REPEAT, MoreAction.SLEEP_TIMER, MoreAction.LYRICS), MoreAction.entries.filter { it.keepsMenu })
    }
}
