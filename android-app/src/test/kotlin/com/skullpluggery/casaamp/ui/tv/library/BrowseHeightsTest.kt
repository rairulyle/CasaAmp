package com.skullpluggery.casaamp.ui.tv.library

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadgeHeight
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.frame.BarGap
import com.skullpluggery.casaamp.ui.tv.frame.BarItemHeight
import com.skullpluggery.casaamp.ui.tv.frame.heroTextHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* The drawn heights of a card's name and second line: single lines are only as tall as their font. */
private const val CARD_TEXT = 35.2f

class BrowseHeightsTest {
    private val underBar = CasaSpace.edgeVertical + BarItemHeight + BarGap
    private val screen = WindowLayout(960.dp, 540.dp, television = true)

    private fun cardBottom(fontScale: Float): Float {
        val columns = screen.libraryColumns
        val width = screen.width - screen.edges.start - screen.edges.end - CasaSpace.control * 2
        val picture = (width - CasaSpace.medium * (columns - 1)) / columns
        val room = browsePathRoom((pathLine.value * fontScale).dp, tabsLeaveRoom = !screen.chipsBelowTabs)
        return (underBar + tabsHeight + room + ScrollRoom + picture + CasaSpace.control + (CARD_TEXT * fontScale).dp).value
    }

    @Test
    fun aFoldersFirstCardsEndAboveTheScreensBottom() {
        listOf(1f, 1.15f, 1.3f).forEach { scale -> assertTrue(cardBottom(scale) <= screen.height.value, "$scale: ${cardBottom(scale)}") }
        assertTrue(cardBottom(1.3f) <= screen.height.value / 1.5f)
    }

    @Test
    fun theHeroHoldsATitleOfTwoLinesWithItsDetailsAndQuality() {
        val text = CasaType.hero.lineHeight.value * 2 + CasaType.body.lineHeight.value
        val needed = text.dp + CasaSpace.small * 2 + QualityBadgeHeight + CasaSpace.medium
        assertTrue(needed <= heroTextHeight(screen.heroBottom, top = underBar))
    }

    @Test
    fun thePathStandsClearOfTabsWithoutRoomUnderThem() {
        assertEquals(11.dp, browsePathRoom(17.dp, tabsLeaveRoom = true))
        assertEquals(21.dp, browsePathRoom(17.dp, tabsLeaveRoom = false))
    }
}
