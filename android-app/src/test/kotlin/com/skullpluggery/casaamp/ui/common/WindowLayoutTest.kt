package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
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

    @Test fun aTvKeepsTheSizesItsScreensWereDesignedWith() {
        assertEquals(Edges(CasaSpace.edgeHorizontal, CasaSpace.edgeVertical, CasaSpace.edgeHorizontal, CasaSpace.edgeVertical), tv.edges)
        assertEquals(tv.edges, tv.textEdges)
        assertEquals(LIBRARY_COLUMNS, tv.libraryColumns)
        assertEquals(384.dp, tv.panelWidth)
        assertEquals(256.dp, tv.itemArtSize)
        assertEquals(MenuRowHeight, tv.menuRowHeight)
        assertEquals(0.dp, tv.indexBarInList)
        assertFalse(tv.compact || tv.sectionsBelow || tv.artAbove)
        assertTrue(tv.settingsPanes && tv.connectBeside && tv.deckInHalf && tv.artShown)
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
        assertEquals(DestinationsPlace.Below, touched(999.dp, 700.dp).destinations)
        assertEquals(DestinationsPlace.Below, touched(700.dp, 360.dp).destinations, "too narrow for a bar at the top")
        assertEquals(DestinationsPlace.Top, touched(1000.dp, 700.dp).destinations)
        assertEquals(DestinationsPlace.Top, tv.destinations)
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
        assertEquals(274.dp, tv.homeHeroHeight, "the first shelf stands whole under it")
    }

    @Test fun homesShelvesStartInOnePlaceBeforeAnythingOfTheHeroIsKnown() {
        (phones + tv).forEach { layout ->
            listOf(64.dp, 80.dp, 112.dp).forEach { above -> assertEquals(layout.homeHeroHeight, above + layout.homeHeroItemHeight(above), "$layout") }
        }
    }

    @Test fun onlyInALowWindowDoTheDestinationsStandAtTheTopWithoutTheirNames() {
        assertEquals(DestinationsPlace.TopAsIcons, coverSideways.destinations)
        assertEquals(DestinationsPlace.Top, touched(1000.dp, 369.dp).destinations)
        assertTrue((phones - coverSideways - halfBelow).none { it.destinations == DestinationsPlace.TopAsIcons })
    }

    @Test fun aBarAtTheBottomReachesFromEndToEndOnlyWhereAThumbDoes() {
        listOf(cover, halfBeside).forEach { assertTrue(it.width <= it.bottomBarMostWidth, "$it") }
        assertTrue(touched(999.dp, 700.dp).let { it.bottomBarMostWidth < it.width })
        assertEquals(Dp.Infinity, book.bottomBarMostWidth, "the fold lies between two destinations")
    }

    @Test fun panelsFillACompactWindowAndLeaveSomethingBesideThemElsewhere() {
        phones.forEach { if (it.compact) assertEquals(it.width, it.panelWidth) else assertTrue(it.panelWidth < it.width * 0.6f, "$it") }
    }

    @Test fun nowPlayingStacksOnlyInAnUprightWindow() {
        assertEquals(listOf(false, true, true, false, true, false), phones.map { it.artAbove })
        assertTrue(phones.none { it.deckInHalf }, "only a TV's turntable fills the window's side")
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
        val top = layout.laptop?.end ?: layout.edges.top
        return layout.height - top - layout.edges.bottom - (if (layout.laptop != null) CasaSpace.medium else art) - words - 80.dp - transport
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
        assertEquals(96.dp, unfoldedPortrait.volumeBar(short = false))
        assertNull(touched(300.dp, 640.dp).volumeBar(short = true))
        listOf(tv, tv.copy(fontScale = 1.3f)).forEach { assertNotNull(it.volumeBar(short = true), "$it") }
        assertNotNull(cover.copy(fontScale = 2f).volumeBar(short = false), "on its own line there is room again")
    }

    private val book = unfoldedLandscape.copy(hinge = Hinge(upright = true, start = 408.dp, end = 415.dp))
    private val laptop = unfoldedPortrait.copy(hinge = Hinge(upright = false, start = 408.dp, end = 415.dp))

    @Test fun aBookKeepsItsControlsToOneSideOfTheFold() {
        assertTrue(book.sectionsBelow)
        assertTrue(book.width - book.edges.end - book.playerEnd <= 408.dp)
        assertEquals(415.dp, book.width - book.panelWidth)
        assertTrue(book.settingsPanes)
        val categoriesEnd = book.edges.start + CasaSpace.control + book.settingsCategoriesWidth
        assertTrue(categoriesEnd <= 408.dp && categoriesEnd + book.settingsPanesGap >= 415.dp)
        assertFalse(book.artAbove || book.deckInHalf)
    }

    @Test fun aLaptopHasTheArtworkUprightAndTheControlsFlat() {
        assertTrue(laptop.artAbove && laptop.artShown)
        assertEquals(unfoldedPortrait.panelWidth, laptop.panelWidth)
    }
}
