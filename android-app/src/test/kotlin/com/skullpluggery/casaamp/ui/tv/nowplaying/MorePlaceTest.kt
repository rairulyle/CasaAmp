package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MorePlaceTest {
    private val bar = 24.dp
    private val all = MoreAction.entries.size
    private val phone = touched(411.dp, 914.dp)
    private val sideways = touched(914.dp, 411.dp)
    private val unfolded = touched(707.dp, 841.dp)
    private val unfoldedSideways = touched(841.dp, 701.dp)
    private val book = unfoldedSideways.copy(hinge = Hinge(upright = true, start = 420.dp, end = 420.dp))
    private val laptop = unfolded.copy(hinge = Hinge(upright = false, start = 420.dp, end = 420.dp))

    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)

    private val opened = listOf(
        phone to chevron(20.dp, 640.dp),
        phone to chevron(350.dp, 600.dp),
        touched(360.dp, 640.dp) to chevron(300.dp, 370.dp),
        sideways to chevron(242.dp, 160.dp),
        sideways to chevron(800.dp, 120.dp),
        unfolded to chevron(24.dp, 560.dp),
        unfolded to chevron(640.dp, 560.dp),
        unfoldedSideways to chevron(390.dp, 420.dp),
        unfoldedSideways to chevron(740.dp, 380.dp),
        book to chevron(444.dp, 420.dp),
        book to chevron(740.dp, 380.dp),
        laptop to chevron(24.dp, 540.dp),
        laptop to chevron(640.dp, 470.dp),
        phone to pill(328.dp, 440.dp),
        touched(360.dp, 840.dp) to pill(277.dp, 374.dp),
        touched(416.dp, 657.dp) to pill(333.dp, 191.dp),
        touched(360.dp, 640.dp) to pill(277.dp, 174.dp),
        unfolded to pill(600.dp, 390.dp),
        television to pill(853.dp, 150.dp),
        television to chevron(868.dp, 170.dp),
        television to chevron(518.dp, 262.dp),
    )

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = bar))

    private fun chevron(left: Dp, top: Dp) = DpRect(left, top, left + 43.dp, top + 43.dp)

    private fun pill(left: Dp, top: Dp) = DpRect(left, top, left + 59.dp, top + 42.dp)

    private fun apart(a: DpRect, b: DpRect) = a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top

    @Test fun everyActionAndTheWayToCloseShowInEveryWindow() = opened.forEach { (layout, chevron) ->
        val place = morePlace(layout, chevron, all)
        val case = "$chevron in $layout: ${place.list}"
        assertTrue(place.list.left >= 0.dp && place.list.right <= layout.width, case)
        assertTrue(place.list.top >= layout.handleTop && place.list.bottom <= layout.height - layout.insets.bottom, case)
        assertTrue(place.list.height >= TouchTarget * place.rows && place.rows * place.columns >= all, case)
        assertEquals(chevron, place.close, case)
        assertTrue(apart(place.list, place.close), case)
        assertTrue(place.cell >= 150.dp, case)
    }

    @Test fun aListThatHoldsAllItsRowsDoesNotScrollWhereverItStands() {
        (0..40).map { chevron(740.dp, 200.dp + it.dp * 0.381f) }.forEach { assertFalse(morePlace(unfoldedSideways, it, all - 1).scrolls, "$it") }
        assertTrue(morePlace(touched(320.dp, 240.dp), chevron(260.dp, 60.dp), all).scrolls)
    }

    @Test fun fromThePillsItStandsAboveOrBesideTheTransport() = opened.filter { (_, anchor) -> anchor.width == 59.dp }.forEach { (layout, pill) ->
        val list = morePlace(layout, pill, all).list
        assertTrue(list.right <= pill.left || list.bottom <= pill.top, "$list by $pill in $layout")
    }

    @Test fun theListKeepsToTheChevronsSideOfAFold() {
        opened.filter { (layout, _) -> layout.book != null }.forEach { (layout, chevron) -> assertTrue(morePlace(layout, chevron, all).list.left >= layout.book!!.end) }
        opened.filter { (layout, _) -> layout.laptop != null }.forEach { (layout, chevron) -> assertTrue(morePlace(layout, chevron, all).list.top >= layout.laptop!!.end) }
        assertTrue(morePlace(book, chevron(20.dp, 420.dp), all).list.right <= 420.dp)
    }

    @Test fun itStandsAboveWhatOpenedItElseUnderItElseBesideIt() {
        assertTrue(morePlace(phone, chevron(20.dp, 640.dp), all).list.bottom < 640.dp)
        assertTrue(morePlace(phone, chevron(20.dp, 60.dp), all).list.top > 103.dp)
        assertTrue(morePlace(unfoldedSideways, chevron(390.dp, 420.dp), all).list.left > 433.dp)
        assertTrue(morePlace(unfoldedSideways, chevron(740.dp, 380.dp), all).list.right < 740.dp)
    }

    @Test fun onlyALowWindowSharesTheActionsAmongColumns() {
        assertEquals(1, morePlace(phone, chevron(20.dp, 640.dp), all).columns)
        assertEquals(1, morePlace(book, chevron(444.dp, 420.dp), all).columns)
        assertEquals(2, morePlace(sideways, chevron(242.dp, 160.dp), all).columns)
        assertEquals(2, morePlace(laptop, chevron(24.dp, 540.dp), all).columns)
    }

    @Test fun aWindowTooSmallForAllKeepsTheListInsideAndTheWayToCloseBesideIt() {
        val tiny = touched(320.dp, 240.dp)
        val place = morePlace(tiny, chevron(260.dp, -30.dp), all)
        assertTrue(place.list.top >= 24.dp && place.list.bottom <= 216.dp)
        assertTrue(place.close.top >= 24.dp && apart(place.list, place.close))
    }

    @Test fun theLyricsCardComingOrGoingMovesNothing() = opened.forEach { (layout, chevron) ->
        assertEquals(morePlace(layout, chevron, all), morePlace(layout.withLyricsCard(), chevron, all))
    }

    @Test fun theOpenMenuStaysWhereItWasOpened() {
        val menu = MoreMenu()
        val before = chevron(20.dp, 640.dp)
        val after = chevron(20.dp, 685.dp)
        menu.stands(before, phone)
        menu.show()
        menu.stands(after, phone.withLyricsCard())
        assertEquals(before, menu.anchor)
        assertFalse(menu.closesInPlace)
        menu.close()
        assertEquals(before, menu.anchor, "not while it leaves either")
        menu.show()
        assertEquals(after, menu.anchor)
        assertTrue(menu.closesInPlace)
    }

    @Test fun aTurnedOrFoldedWindowTakesTheOpenMenuAlong() {
        val menu = MoreMenu()
        menu.stands(chevron(20.dp, 640.dp), phone)
        menu.show()
        menu.stands(chevron(242.dp, 160.dp), sideways)
        assertEquals(chevron(242.dp, 160.dp), menu.anchor)
        menu.stands(chevron(390.dp, 420.dp), unfoldedSideways)
        menu.stands(chevron(444.dp, 420.dp), book)
        assertEquals(chevron(444.dp, 420.dp), menu.anchor)
    }
}
