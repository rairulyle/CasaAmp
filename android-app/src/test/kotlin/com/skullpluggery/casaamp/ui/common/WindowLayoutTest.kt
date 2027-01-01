package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.tv.connect.entryWidth
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowLayoutTest {
    private val tv = WindowLayout(960.dp, 540.dp, television = true)
    private val unfoldedLandscape = touched(823.dp, 707.dp)
    private val unfoldedPortrait = touched(707.dp, 823.dp)
    private val cover = touched(369.dp, 905.dp)
    private val coverSideways = touched(905.dp, 369.dp)
    private val halfBeside = touched(405.dp, 707.dp)
    private val halfBelow = touched(823.dp, 345.dp)
    private val phones = listOf(unfoldedLandscape, unfoldedPortrait, cover, coverSideways, halfBeside, halfBelow)

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    @Test fun aShortPhonesPageHasASmallerCover() {
        val sizes = listOf(416 to 657, 360 to 640, 360 to 840, 616 to 816, 914 to 411).map { (width, height) -> WindowLayout(width.dp, height.dp, television = false).itemArtSize }
        assertEquals(listOf(100.dp, 100.dp, 160.dp, 216.dp, 160.dp), sizes)
    }

    @Test fun aNarrowShelfHasItsChipsUnderItsTitleOnceTheyDoNotFitBesideIt() {
        fun window(width: Int, scale: Float) = WindowLayout(width.dp, 840.dp, television = false, fontScale = scale, textScale = SystemText(scale))
        assertEquals(listOf(false, false, true, true), listOf(411 to 1f, 360 to 1f, 360 to 1.5f, 411 to 1.5f).map { (width, scale) -> window(width, scale).shelfActionsBelow })
        assertEquals(false, window(700, 1.5f).shelfActionsBelow)
    }

    @Test fun aTvKeepsTheSizesItsScreensWereDesignedWith() {
        assertEquals(Edges(CasaSpace.edgeHorizontal, CasaSpace.edgeVertical, CasaSpace.edgeHorizontal, CasaSpace.edgeVertical), tv.edges)
        assertEquals(tv.edges, tv.textEdges)
        assertEquals(LIBRARY_COLUMNS, tv.libraryColumns)
        assertEquals(256.dp, tv.itemArtSize)
        assertEquals(MenuRowHeight, tv.menuRowHeight)
        assertEquals(0.dp, tv.indexBarInList)
        assertFalse(tv.compact || tv.sectionsBelow || tv.artAbove)
        assertTrue(tv.settingsPanes && tv.deckInHalf && tv.artShown)
    }

    @Test fun contentStaysClearOfTheSystemsBarsAndTheCutout() {
        phones.forEach { layout ->
            assertTrue(layout.edges.top >= layout.insets.top && layout.edges.bottom >= layout.insets.bottom, "$layout")
        }
        val cutoutAtTheLeft = WindowLayout(905.dp, 369.dp, television = false, insets = Edges(start = 60.dp))
        assertEquals(60.dp + CasaSpace.small, cutoutAtTheLeft.edges.start)
        assertEquals(CasaSpace.edgeHorizontal, cutoutAtTheLeft.edges.end)
    }

    @Test fun theDestinationsStandAtTheTopOnlyWhereTheyFit() {
        assertEquals(listOf(true, true, true, false, true, false), phones.map { it.sectionsBelow })
    }

    @Test fun columnsFollowTheWidth() {
        assertEquals(listOf(5, 4, 2, 5, 2, 5), phones.map { it.libraryColumns })
        assertEquals(2, touched(220.dp, 400.dp).libraryColumns)
    }

    @Test fun theIndexBarTakesFromTheListOnlyWhatTheMarginLacks() {
        assertEquals(IndexBarWidth - CasaSpace.small, touched(411.dp, 900.dp).indexBarInList)
        assertEquals(0.dp, touched(900.dp, 900.dp).indexBarInList)
        val barAtTheEnd = WindowLayout(905.dp, 369.dp, television = false, insets = Edges(end = 60.dp))
        assertEquals(IndexBarWidth - CasaSpace.small, barAtTheEnd.indexBarInList, "never under the system's bar")
    }

    @Test fun onlyHomeHasAHero() {
        assertTrue(showsHero(Destination.Home))
        listOf(Destination.Library, Destination.Search, Destination.NowPlaying, null).forEach { assertFalse(showsHero(it), "$it") }
    }

    @Test fun homesOwnHeroLeavesAShelfInView() {
        phones.forEach { assertTrue(it.height - it.homeHeroHeight >= 130.dp, "$it") }
        assertEquals(listOf(false, false, false, true, false, true), phones.map { it.homeHeroLow })
        assertTrue(tv.homeHeroLow)
        assertEquals(282.dp, tv.homeHeroHeight, "the first shelf stands whole under it")
    }

    @Test fun onlyAnUprightPhonesHeroIsTallerThanWide() {
        assertEquals(listOf(true, false, false, false), listOf(411.dp to 914.dp, 914.dp to 411.dp, 851.dp to 882.dp, 1280.dp to 800.dp).map { (width, height) -> touched(width, height).homeHeroAspect < 1f })
        assertTrue(tv.homeHeroAspect > 1f)
    }

    @Test fun homesShelvesStartInOnePlaceBeforeAnythingOfTheHeroIsKnown() {
        (phones + tv).forEach { layout ->
            listOf(64.dp, 80.dp, 112.dp).forEach { above -> assertEquals(layout.homeHeroHeight, above + layout.homeHeroItemHeight(above), "$layout") }
        }
    }

    @Test fun aPanelIsNoWiderThanThePlatformsSheet() {
        (phones + tv).forEach { assertEquals(minOf(it.width, 640.dp), it.panelWidth, "$it") }
        assertTrue(touched(891.dp, 411.dp).panelRisesWhole)
        assertFalse(touched(411.dp, 891.dp).panelRisesWhole || touched(1280.dp, 800.dp).panelRisesWhole)
    }

    @Test fun aPanelsTitleGivesWayToTheKeyboardOnlyInALowWindow() {
        val sideways = WindowLayout(914.dp, 411.dp, television = false)
        val upright = WindowLayout(411.dp, 914.dp, television = false)
        assertEquals(listOf(false, true, true), listOf(sideways, upright, tv).map { it.panelTitleShown(keyboard = true) })
        assertEquals(true, sideways.panelTitleShown(keyboard = false))
    }

    @Test fun whatIsInASheetKeepsClearOfACutoutThatTheSheetReaches() {
        fun start(width: Int) = WindowLayout(width.dp, 360.dp, television = false, insets = Edges(start = 60.dp)).sheetSides.start
        assertEquals(listOf(60.dp, 40.dp, CasaSpace.large), listOf(640, 680, 914).map(::start))
    }

    @Test fun nowPlayingStacksOnlyInANarrowWindowOrOneMuchHigherThanWide() {
        val columns = listOf(600 to 800, 616 to 816, 752 to 835, 768 to 1024, 859 to 954, 900 to 900)
        val stacks = listOf(411 to 450, 416 to 657, 599 to 780, 600 to 810, 744 to 1133, 800 to 1280)
        columns.forEach { (width, height) -> assertFalse(touched(width.dp, height.dp).artAbove, "$width x $height") }
        stacks.forEach { (width, height) -> assertTrue(touched(width.dp, height.dp).artAbove, "$width x $height") }
    }

    @Test fun anOpenFoldHeldUprightHasItsArtworkInHalfOfItsWidthWhereTheTextHasTheRoom() {
        listOf(Folds.ultraUpright, Folds.ultraUprightSmaller, unfoldedPortrait, touched(700.dp, 840.dp)).map { it.copy(deck = false) }.forEach {
            assertEquals(it.width / 2, it.artMaxWidth, "$it")
            assertNotNull(it.volumeBar(short = true), "$it")
        }
        listOf(Folds.upright, touched(690.dp, 829.dp), Folds.ultraWide, tv).forEach { assertEquals(it.width * 0.44f, it.artMaxWidth, "$it") }
    }

    @Test fun nowPlayingHasColumnsInAWindowThatIsNotUpright() {
        assertEquals(listOf(false, false, true, false, true, false), phones.map { it.artAbove })
        phones.filter { it.deckInHalf }.forEach { assertTrue(!it.artAbove && it.height >= it.width / 2, "$it") }
        assertTrue(Folds.wide.deckInHalf)
        assertFalse(Folds.coverSideways.deckInHalf, "too low for a turntable as wide as its half")
    }

    @Test fun theTextBesideOrUnderTheArtworkKeepsItsRoom() {
        phones.forEach { layout ->
            val left = when {
                layout.artAbove -> layout.height - layout.artMaxHeight - layout.edges.top - layout.edges.bottom
                else -> layout.width - layout.artMaxWidth - layout.textEdges.start - layout.textEdges.end
            }
            assertTrue(left >= 290.dp, "$left left in $layout")
        }
    }

    @Test fun theArtworkAboveLeavesTheControlsTheirRoomOrGoes() {
        phones.filter { it.artAbove }.forEach { layout ->
            assertTrue(layout.artShown, "$layout")
            assertTrue(layout.artMaxHeight >= layout.height * 0.35f, "$layout")
        }
        assertFalse(touched(369.dp, 500.dp).artShown)
    }

    @Test fun whatTheMusicPlaysFromNeverTakesTheControlsRoom() {
        val sizes = phones + touched(369.dp, 440.dp) + touched(640.dp, 360.dp)
        listOf(1f, 1.3f).flatMap { scale -> sizes.map { it.copy(fontScale = scale) } }.filter { it.columnHoldsSource }.forEach {
            assertTrue(middleOf(it) - (20.dp * it.fontScale + 6.dp) >= (-0.5).dp, "$it")
        }
        assertTrue(tv.columnHoldsSource && unfoldedLandscape.columnHoldsSource)
        assertFalse(coverSideways.columnHoldsSource)
    }

    /* What the title, names, quality, bar, times and transport leave between them, at their tallest for that window. */
    private fun middleOf(layout: WindowLayout): Dp {
        val art = if (layout.artAbove && layout.artShown) layout.artMaxHeight + CasaSpace.medium else 0.dp
        val names = 28.dp * layout.fontScale + 10.dp
        val words = 38.dp * layout.fontScale + names * 2 + 44.dp
        val transport = CasaSpace.small + layout.transportButton
        return layout.height - layout.edges.top - layout.edges.bottom - art - words - 80.dp - transport
    }

    @Test fun aTvsColumnIsTheSameAtEverySizeOfItsFont() {
        listOf(1f, 1.15f, 1.3f).map { tv.copy(fontScale = it) }.forEach {
            assertTrue(it.columnHoldsSource, "$it")
            assertFalse(it.speakerBelowTimes, "$it")
            assertEquals(36.dp, it.qualityHeight, "$it")
        }
    }

    @Test fun theSpeakerLeavesTheTimesOnlyWhereItsNameWouldNotFitBetweenThem() {
        phones.forEach { assertFalse(it.speakerBelowTimes, "$it") }
        assertTrue(cover.copy(fontScale = 2f).speakerBelowTimes)
        assertFalse(coverSideways.copy(fontScale = 2f).speakerBelowTimes, "too low for one more line")
    }

    @Test fun theVolumesBarGivesWayBeforeTheSpeakersName() {
        assertNotNull(cover.volumeBar(short = true))
        assertNull(cover.volumeBar(short = false), "hours take its room")
        assertNotNull(cover.volumeBar(duration = 212))
        listOf(null, 0, 3_600).forEach { assertNull(cover.volumeBar(duration = it), "$it") }
        assertEquals(96.dp, touched(800.dp, 1280.dp).volumeBar(short = false))
        assertNull(touched(300.dp, 640.dp).volumeBar(short = true))
        listOf(tv, tv.copy(fontScale = 1.3f)).forEach { assertNotNull(it.volumeBar(short = true), "$it") }
        assertNotNull(cover.copy(fontScale = 2f).volumeBar(short = false), "on its own line there is room again")
    }

    @Test fun anItemPageOpensWithItsButtonsInViewOnALowCoverDisplay() {
        val barsTop = Folds.cover.height - Folds.cover.edges.bottom - 136.dp
        assertTrue(Folds.cover.edges.top + ITEM_PAGE_AROUND_ART + Folds.cover.itemArtSize <= barsTop - CasaSpace.medium)
        assertEquals(160.dp, Folds.ultraCover.itemArtSize)
        assertEquals(160.dp, cover.itemArtSize)
    }

    @Test fun anItemsButtonsStandInOneRowBesideItsArtwork() {
        (Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra).filter { !it.compact }.forEach {
            assertTrue(it.width - it.edges.start - it.edges.end - CasaSpace.control * 2 - CasaSpace.large - it.itemArtSize >= 315.dp, "$it")
        }
        listOf(Folds.wide, Folds.ultraUpright, Folds.ultraUprightSmaller, Folds.ultraWide).forEach { assertEquals(256.dp, it.itemArtSize, "$it") }
    }

    @Test fun libraryHasAsManyColumnsAsFitAFold() {
        assertEquals(listOf(2, 4, 5, 3), Folds.fold8.map { it.libraryColumns })
        assertEquals(listOf(2, 5, 5, 5), Folds.ultra.map { it.libraryColumns })
    }

    @Test fun theCodeForAnotherDeviceIsLargeAndWholeInEveryWindow() {
        assertEquals(302.dp, tv.codeSize)
        assertFalse(tv.entryBeside || tv.entryBrandAbove)
        (phones + Folds.fold8AtOtherSizes + Folds.fold8 + Folds.ultra + tv).forEach {
            val room = it.width - it.textEdges.start - it.textEdges.end
            assertTrue(it.codeSize >= 160.dp && it.codeSize <= room, "$it")
            assertTrue(it.codeSize + it.edges.top + it.edges.bottom <= it.height, "$it")
        }
    }

    @Test fun theCodeAndTheWordsStandBesideEachOtherExceptInOneColumn() {
        val tablet = touched(1280.dp, 800.dp)
        assertTrue((listOf(tv, tablet, unfoldedLandscape, unfoldedPortrait, coverSideways) + Folds.wide + Folds.upright).all { it.entryHalves })
        assertFalse((listOf(cover, halfBeside) + Folds.cover + Folds.ultraCover).any { it.entryHalves })
        assertTrue((phones + tablet + tv).filter { it.entryHalves }.all { it.codeSize * 2 + EntryOrWidth <= it.entryHalvesWidth })
    }

    @Test fun theLogoInTheCornerIsClearOfTheColumn() {
        (phones + Folds.fold8AtOtherSizes + Folds.fold8 + Folds.ultra + tv).filter { !it.entryBrandAbove }.forEach {
            assertTrue((it.width - entryWidth) / 2 >= (if (it.entryBrandNamed) 200.dp else 80.dp), "$it")
        }
    }

    @Test fun aFold8HasTheArrangementOfAPhoneClosedAndOfATabletOpen() {
        assertEquals(
            listOf(BarArrangement.TWO_AT_BOTTOM, BarArrangement.ONE_AT_BOTTOM, BarArrangement.ONE_AT_BOTTOM, BarArrangement.ONE_AT_BOTTOM),
            Folds.fold8.map { it.bars },
        )
        assertEquals(listOf(true, false, false, false), Folds.fold8.map { it.artAbove })
        assertEquals(listOf(false, false, true, false), Folds.fold8.map { it.settingsPanes })
        assertTrue((Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra).all { it.artShown })
    }
}

/* What an album's page has above and under its artwork, down to the end of its buttons. */
private val ITEM_PAGE_AROUND_ART = 301.dp
