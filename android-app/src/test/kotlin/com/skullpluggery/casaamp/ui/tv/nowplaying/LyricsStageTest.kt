package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.style
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class LyricsStageTest {
    private fun shown(on: Boolean = true, present: Boolean = true) =
        LyricsShown(Lyrics.Plain("one"), present = present, on = on, toggle = {}, shiftMs = 0, stepShift = {})

    @Test
    fun lyricsAreOfferedWhereThereAreSomeAndTheyAreOn() {
        assertTrue(shown().offeredFor(previewNowPlaying))
        assertFalse(shown(present = false).offeredFor(previewNowPlaying))
        assertFalse(shown(on = false).offeredFor(previewNowPlaying))
        assertFalse(shown().offeredFor(null))
    }

    @Test
    fun nowPlayingOpensOnThePlayer() = assertFalse(LyricsChoice().open)

    @Test
    fun theChoiceHoldsPastATrackWithoutLyrics() {
        val choice = LyricsChoice()
        choice.moved(open = false, offered = false)
        assertFalse(choice.open, "the track ended them, not the listener")
        listOf(false, true).forEach { chosen ->
            choice.moved(open = chosen, offered = true)
            choice.moved(open = false, offered = false)
            assertEquals(chosen, choice.open)
        }
    }

    @Test
    fun onATelevisionTheCardStandsClearOfTheEdge() {
        val tv = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)
        assertEquals(tv.edges, WindowLayout(960.dp, 540.dp, television = true).edges, "the margins stay as they were")
        assertTrue(tv.withLyricsCard().insets.bottom - 8.dp - 48.dp >= TelevisionInsets.bottom)
        assertEquals(tv, tv.withLyricsCard().withoutLyricsCard)
    }

    @Test
    fun aFingerThatLetsGoDecidesByPlaceUnlessItWasFast() {
        assertTrue(opensWhenLetGo(progress = 0.4f, speed = 0f, wasOpen = false))
        assertFalse(opensWhenLetGo(progress = 0.3f, speed = 0f, wasOpen = false))
        assertTrue(opensWhenLetGo(progress = 0.3f, speed = 1f, wasOpen = false))
        assertTrue(opensWhenLetGo(progress = 0.05f, speed = 2f, wasOpen = false))
        assertTrue(opensWhenLetGo(progress = 0.7f, speed = 0f, wasOpen = true))
        assertFalse(opensWhenLetGo(progress = 0.6f, speed = 0f, wasOpen = true))
        assertFalse(opensWhenLetGo(progress = 0.95f, speed = -2f, wasOpen = true))
    }

    @Test
    fun theCardGrowsIntoTheScreen() {
        val card = Rect(20f, 900f, 480f, 1_000f)
        val screen = Size(500f, 1_000f)
        assertEquals(card, growingCard(card, screen, 0f))
        assertEquals(Rect(10f, 450f, 490f, 1_000f), growingCard(card, screen, 0.5f))
        assertEquals(Rect(0f, 0f, 500f, 1_000f), growingCard(card, screen, 1.02f))
    }

    @Test
    fun theCardKeepsToTheMiddleOfAWideColumn() {
        assertEquals(24f..376f, cardAcross(24f, 376f, maxWidth = 600f))
        assertEquals(200f..800f, cardAcross(0f, 1_000f, maxWidth = 600f))
    }

    @Test
    fun theCardsRoomComesOffTheBottom() {
        val window = WindowLayout(411.dp, 914.dp, television = false, insets = Edges(top = 40.dp, bottom = 24.dp))
        assertEquals(window.edges.bottom + 56.dp, window.withLyricsCard().edges.bottom)
        assertEquals(window.edges.top, window.withLyricsCard().edges.top)
    }

    @Test
    fun wordsBesideTheCoverStartUnderTheHandle() {
        val sideways = WindowLayout(914.dp, 411.dp, television = false, insets = Edges(top = 24.dp))
        listOf(sideways, sideways.copy(width = 841.dp, height = 701.dp), sideways.copy(insets = Edges())).forEach {
            assertTrue(wordsTop(it) >= it.insets.top + 28.dp)
            assertTrue(wordsTop(it) >= it.textEdges.top)
        }
    }

    @Test
    fun besideTheLinesTheCoverHasWhatItNeedsAndTheyHaveTheRest() {
        val tv = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)
        val fold = WindowLayout(835.dp, 752.dp, television = false)
        assertEquals(317.8f, tv.lyricsControlsWidth.value, 0.1f)
        assertEquals(835 * 0.42f, fold.lyricsControlsWidth.value, 0.1f)
        assertEquals(752 * 0.42f, fold.copy(width = 752.dp, height = 835.dp).lyricsControlsWidth.value, 0.1f)
        assertEquals(280.dp, WindowLayout(914.dp, 411.dp, television = false).lyricsControlsWidth)
        assertEquals(268.8f, WindowLayout(640.dp, 360.dp, television = false).lyricsControlsWidth.value, 0.1f)
    }

    @Test
    fun aLineAtEitherEndGoesAsAWhole() {
        fun shows(top: Int, rows: Int = 1) = lineShows(top.dp, top.dp + 40.dp * rows, room = 400.dp)
        assertEquals(1f, shows(top = 100))
        assertEquals(1f, shows(top = 16))
        assertEquals(0.5f, shows(top = 4))
        assertEquals(0f, shows(top = -8), "its letters start lower than its row")
        assertEquals(1f, shows(top = 208))
        assertEquals(0.5f, shows(top = 284), 0.01f)
        assertEquals(0f, shows(top = 360))
        assertEquals(0f, shows(top = 330, rows = 2), "the first row alone would read as cut")
    }

    @Test
    fun inTheColumnTheLinesAreAsLargeAsItsWidthTakes() {
        assertEquals(32f, linesTypeIn(554.dp).size)
        assertTrue(linesTypeIn(394.dp).size in 25f..27f)
        assertEquals(22f, linesTypeIn(200.dp).size)
    }

    @Test
    fun aPassedLineIsShownInTheColumnOnlyWhereManyFit() {
        assertEquals(80.dp, restIn(high = 500.dp, row = 30.dp, space = 10.dp))
        assertEquals(0.dp, restIn(high = 310.dp, row = 32.dp, space = 11.dp))
    }

    @Test
    fun largerLinesLeaveALowPageRoomForTheNextLine() {
        val larger = LyricsLook.SPOTLIGHT.style.size
        assertEquals(usualCurrentLine, pageLines(640.dp, 290.dp, larger).size, 0.01f)
        assertEquals(32f, pageLines(640.dp, 290.dp, larger = 1f).size)
    }

    @Test
    fun largerLinesGrowOnlyWhereTheWidthTakesThem() {
        val larger = LyricsLook.SPOTLIGHT.style.size
        assertEquals(32f * larger, pageLines(640.dp, 480.dp, larger).size)
        assertEquals(32f, pageLines(300.dp, 480.dp, larger = 1f).size)
        assertEquals(usualCurrentLine, pageLines(300.dp, 480.dp, larger).size, 0.01f, "no smaller than the usual current line")
        assertTrue(linesTypeIn(394.dp, larger).size > linesTypeIn(394.dp).size * 1.2f)
    }

    @Test
    fun aLongLineWaitsAndIsAllThereBeforeItEnds() {
        assertEquals(0f, lineSlid(0.1f))
        assertEquals(1f, lineSlid(0.85f))
        assertTrue(lineSlid(0.5f) in 0.4f..0.6f)
    }

    @Test
    fun aBreakFillsUntilItsEnd() {
        assertEquals(0.5f, breakPassed(LyricsBrief.Break(2, fromMs = 10_000, toMs = 20_000), seconds = 15.0))
        assertEquals(1f, breakPassed(LyricsBrief.Break(2, fromMs = 10_000, toMs = 20_000), seconds = 25.0))
        assertEquals(0f, breakPassed(LyricsBrief.Break(2, fromMs = 10_000, toMs = null), seconds = 15.0))
    }
}
