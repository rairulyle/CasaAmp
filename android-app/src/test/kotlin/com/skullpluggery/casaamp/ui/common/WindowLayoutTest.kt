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
        assertEquals(270.dp, tv.heroBottom)
        assertEquals(LIBRARY_COLUMNS, tv.libraryColumns)
        assertEquals(384.dp, tv.panelWidth)
        assertEquals(256.dp, tv.itemArtSize)
        assertEquals(MenuRowHeight, tv.menuRowHeight)
        assertEquals(36.dp, tv.letterSize)
        assertEquals(Int.MAX_VALUE, tv.sideButtonsPerRow)
        assertFalse(tv.compact || tv.sectionsBelow || tv.artAbove)
        assertTrue(tv.settingsPanes && tv.connectBeside && tv.coverBehindText && tv.deckToEdges && tv.artShown)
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
        assertEquals(listOf(false, true, true, false, true, false), phones.map { it.sectionsBelow })
    }

    @Test fun columnsFollowTheWidth() {
        assertEquals(listOf(5, 4, 2, 5, 2, 5), phones.map { it.libraryColumns })
        assertEquals(2, touched(220.dp, 400.dp).libraryColumns)
    }

    @Test fun theHeroLeavesRoomForAShelfOrGoes() {
        assertEquals(270.dp, assertNotNull(unfoldedLandscape.heroBottom))
        assertEquals(listOf(null, null, null), listOf(cover, halfBeside, unfoldedPortrait).map { it.heroBottom }, "the compact player says the same")
        assertNull(coverSideways.heroBottom)
        assertNull(halfBelow.heroBottom)
    }

    @Test fun onATvHomeAndLibraryKeepTheFocusedItemsHero() {
        assertTrue(showsFocusedHero(Destination.Home, tv) && showsFocusedHero(Destination.Library, tv))
        listOf(Destination.Search, Destination.NowPlaying, null).forEach { assertFalse(showsFocusedHero(it, tv) || showsHero(it, tv), "$it") }
    }

    @Test fun byTouchHomeHasAHeroOfItsOwnInEveryWindow() {
        phones.forEach {
            assertTrue(showsHero(Destination.Home, it), "$it")
            assertFalse(showsFocusedHero(Destination.Home, it), "$it")
        }
    }

    @Test fun byTouchLibraryHasAHeroOnlyWhereItLeavesRoom() {
        assertEquals(listOf(true, false, false, false, false, false), phones.map { showsHero(Destination.Library, it) })
    }

    @Test fun homesOwnHeroLeavesAShelfInView() {
        phones.forEach { assertTrue(it.height - it.homeHeroHeight >= 130.dp, "$it") }
        assertEquals(listOf(false, false, false, true, false, true), phones.map { it.homeHeroLow })
    }

    @Test fun panelsFillACompactWindowAndLeaveSomethingBesideThemElsewhere() {
        phones.forEach { if (it.compact) assertEquals(it.width, it.panelWidth) else assertTrue(it.panelWidth < it.width * 0.6f, "$it") }
    }

    @Test fun nowPlayingStacksOnlyInAnUprightWindow() {
        assertEquals(listOf(false, true, true, false, true, false), phones.map { it.artAbove })
        assertTrue(phones.none { it.deckToEdges }, "only a TV's turntable fills the window's side")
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
            assertTrue(layout.height - layout.artMaxHeight - layout.edges.top - layout.edges.bottom >= 400.dp, "$layout")
        }
        assertFalse(touched(369.dp, 500.dp).artShown)
    }

    @Test fun theSideButtonsStandInOneRowOnlyWhereAllEightFit() {
        assertEquals(listOf(Int.MAX_VALUE, Int.MAX_VALUE, 4, Int.MAX_VALUE, 4, Int.MAX_VALUE), phones.map { it.sideButtonsPerRow })
    }

    @Test fun nowPlayingsControlsKeepTheirHeightInEveryWindow() {
        val sizes = phones + listOf(touched(369.dp, 440.dp), touched(640.dp, 360.dp), touched(480.dp, 300.dp), touched(823.dp, 233.dp), touched(1200.dp, 800.dp))
        listOf(1f, 1.3f).forEach { scale ->
            sizes.map { it.copy(fontScale = scale) }.forEach { layout ->
                val rows = if (layout.sideButtonsPerRow == Int.MAX_VALUE) 1 else 2
                assertTrue(layout.columnMiddle >= TouchTarget * rows, "$layout")
                assertTrue(layout.columnScrolls || middleOf(layout) >= layout.columnMiddle, "${middleOf(layout)} left for the buttons in $layout")
            }
        }
    }

    @Test fun whatTheMusicPlaysFromNeverTakesTheControlsRoom() {
        val sizes = phones + tv + touched(369.dp, 440.dp) + touched(640.dp, 360.dp)
        listOf(1f, 1.3f).flatMap { scale -> sizes.map { it.copy(fontScale = scale) } }.filter { it.columnHoldsSource }.forEach {
            assertTrue(middleOf(it) - 26.dp * it.fontScale >= it.columnMiddle, "$it")
        }
        assertTrue(tv.columnHoldsSource && cover.columnHoldsSource)
        assertFalse(coverSideways.columnHoldsSource)
    }

    /* What the title, names, quality and the transport leave between them, at their tallest for that window. */
    private fun middleOf(layout: WindowLayout): Dp {
        val art = if (layout.artAbove && layout.artShown) layout.artMaxHeight + CasaSpace.medium else 0.dp
        val words = (if (layout.columnShort) 38 + 38 + 44 else 38 + 76 + 44 + 32).dp * layout.fontScale
        return layout.height - layout.edges.top - layout.edges.bottom - art - words - 96.dp
    }

    @Test fun lyricsStandAboveTheButtonsWhereBothHaveRoom() {
        assertEquals(listOf(true, false, false, false, false, false), phones.map { it.columnHoldsLyrics })
        assertTrue(book.columnHoldsLyrics && touched(1280.dp, 800.dp).columnHoldsLyrics)
        (phones + book).filter { it.columnHoldsLyrics }.forEach { assertTrue(middleOf(it) - 26.dp - it.columnButtons >= 120.dp, "$it") }
    }

    @Test fun aPhoneHeldSidewaysShowsAllWithoutScrolling() {
        assertTrue(coverSideways.columnShort)
        assertFalse(coverSideways.columnScrolls)
        assertFalse(tv.columnShort || tv.columnScrolls)
        assertFalse(unfoldedLandscape.columnShort || unfoldedPortrait.columnShort || cover.columnShort)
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
        assertEquals(4, book.sideButtonsPerRow)
        assertFalse(book.artAbove || book.coverBehindText || book.deckToEdges)
    }

    @Test fun aLaptopHasTheArtworkUprightAndTheControlsFlat() {
        assertTrue(laptop.artAbove && laptop.artShown)
        assertFalse(laptop.coverBehindText || laptop.columnScrolls)
        assertEquals(unfoldedPortrait.panelWidth, laptop.panelWidth)
    }
}
