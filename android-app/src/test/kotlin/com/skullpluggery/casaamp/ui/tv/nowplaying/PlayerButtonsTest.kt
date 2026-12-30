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
import kotlin.test.assertTrue

class PlayerButtonsTest {
    private val track = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
    private val spoken = PlayerAction.entries
    private val phone = touched(411.dp, 914.dp)
    private val high = touched(360.dp, 1160.dp)
    private val narrow = touched(360.dp, 740.dp)
    private val sideways = touched(914.dp, 411.dp)
    private val unfolded = touched(707.dp, 823.dp)
    private val low = touched(823.dp, 345.dp)

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    private fun vinyl(layout: WindowLayout, actions: List<PlayerAction> = track) = primaryPlace(NowPlayingLook.VINYL, actions, layout)

    @Test fun theCoverLookHasItsTransportInARow() {
        listOf(phone, sideways, unfolded, low).forEach { assertEquals(PrimaryPlace.Row, primaryPlace(NowPlayingLook.COVER, track, it), "$it") }
    }

    @Test fun theVinylLookStacksPillsWhereTheyFit() {
        listOf(high, high.withLyricsCard()).forEach { assertEquals(PrimaryPlace.Stack, vinyl(it), "$it") }
        listOf(phone, phone.withLyricsCard()).forEach { assertEquals(PrimaryPlace.StackBeside, vinyl(it), "$it") }
        listOf(narrow, narrow.withLyricsCard()).forEach { assertEquals(PrimaryPlace.StackBeside, vinyl(it), "the same with the card and without") }
        assertEquals(PrimaryPlace.StackBeside, vinyl(unfolded))
        assertEquals(PrimaryPlace.StackBeside, vinyl(touched(823.dp, 707.dp).copy(hinge = Hinge(upright = true, start = 408.dp, end = 415.dp))))
        assertEquals(PrimaryPlace.Row, vinyl(phone.copy(fontScale = 2f)), "the names would be cut after a few letters")
        listOf(sideways.withLyricsCard(), low).forEach { assertEquals(PrimaryPlace.Row, vinyl(it), "too low for the pills over the bar") }
    }

    @Test fun aStackAboveTheTitleStandsClearOfTheTurntable() = listOf(high, high.withLyricsCard()).forEach { layout ->
        assertTrue(layout.vinylHeight <= layout.edges.top + layout.roomAboveTitle - stackGap - stackHeight(MOST_PILLS) - stackGap + 0.5.dp, "$layout")
    }

    @Test fun theSkipsOfSpokenItemsStandInARow() {
        listOf(phone, sideways, unfolded).forEach { assertEquals(PrimaryPlace.Row, vinyl(it, spoken), "$it") }
    }

    @Test fun aRowKeepsEveryButtonLargeEnoughAndInside() {
        listOf(296.dp, 312.dp, 363.dp, 660.dp).forEach { column ->
            listOf(1, 3, 5).flatMap { count -> listOf(count to 1, count to 2) }.forEach { (count, ends) ->
                val case = "$column $count $ends"
                val width = rowWidth(column, count, ends)
                assertTrue(width <= column + 24.dp, case)
                val sizes = rowSizes(width, count, ends, button = 64.dp)
                assertTrue(sizes.button >= if (count + ends == 7) 42.dp else 47.dp, "$case ${sizes.button}")
                assertTrue(sizes.button * count + sizes.gap * (count - 1) + 40.dp * ends <= width + 0.5.dp, case)
            }
        }
    }

    @Test fun threeButtonsKeepTheirPlaceWithTheLikeAndWithout() = listOf(312.dp, 363.dp).forEach { width ->
        assertEquals(rowSizes(width, 3, ends = 1, button = 64.dp).run { button to gap }, rowSizes(width, 3, ends = 2, button = 64.dp).run { button to gap })
    }

    @Test fun whatShowsItsNewStateInPlaceKeepsTheMenuOpen() {
        assertEquals(listOf(MoreAction.SHUFFLE, MoreAction.REPEAT, MoreAction.SPEED, MoreAction.SLEEP_TIMER, MoreAction.LYRICS), MoreAction.entries.filter { it.keepsMenu })
    }
}
