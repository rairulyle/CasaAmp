package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/* Five one-line slots of 40 px with 10 px between them: tops 0, 50, 100, 150, 200; the last ends at 240. */
private val five = Slots(tops = intArrayOf(0, 50, 100, 150, 200), heights = IntArray(5) { 40 }, gap = 10)

class LyricsLayoutTest {
    @Test
    fun theCurrentLineIsCurrentAndItsNeighboursNear() {
        val window = 0..9
        assertEquals(LineLook.Current, lineLook(index = 4, current = 4, window = window))
        assertEquals(LineLook.Near, lineLook(index = 3, current = 4, window = window))
        assertEquals(LineLook.Near, lineLook(index = 5, current = 4, window = window))
        assertEquals(LineLook.Far, lineLook(index = 6, current = 4, window = window))
        assertEquals(LineLook.Far, lineLook(index = 0, current = 4, window = window))
    }

    @Test
    fun aLineOutsideTheWindowIsHidden() {
        assertEquals(LineLook.Hidden, lineLook(index = 4, current = 4, window = 5..9))
        assertEquals(LineLook.Hidden, lineLook(index = 9, current = 4, window = 2..6))
    }

    @Test
    fun beforeTheFirstLineTheFirstIsNextAndNothingIsCurrent() {
        assertEquals(LineLook.Near, lineLook(index = 0, current = NO_LINE, window = 0..9))
        assertEquals(LineLook.Far, lineLook(index = 1, current = NO_LINE, window = 0..9))
    }

    @Test
    fun plainLinesAreAllNearInsideTheWindow() {
        assertEquals(LineLook.Near, plainLook(index = 3, window = 0..5))
        assertEquals(LineLook.Hidden, plainLook(index = 6, window = 0..5))
    }

    @Test
    fun theWindowHoldsOnlyLinesThatFitWhole() {
        assertEquals(1..3, visibleWindow(five, offset = -40, viewTop = 0, viewBottom = 160))
        assertEquals(IntRange.EMPTY, visibleWindow(five, offset = 0, viewTop = 0, viewBottom = 30))
    }

    @Test
    fun linesOtherThanTheCurrentOneFitAtTheirSmallerSize() {
        assertEquals(1..4, visibleWindow(five, offset = -40, viewTop = 0, viewBottom = 195, current = 2, shrink = 0.5f))
        assertEquals(1..3, visibleWindow(five, offset = -40, viewTop = 0, viewBottom = 195, current = 4, shrink = 0.5f))
    }

    @Test
    fun shrunkLinesSitTowardTheCurrentLine() {
        assertEquals(0..3, visibleWindow(five, offset = 0, viewTop = 0, viewBottom = 175, current = 2, shrink = 0.5f))
        assertEquals(1f, lineOrigin(index = 1, current = 2))
        assertEquals(0f, lineOrigin(index = 3, current = 2))
        assertEquals(0f, lineOrigin(index = 0, current = NO_LINE))
    }

    @Test
    fun theCurrentLineIsCentredInTheViewport() {
        val target = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 200)
        assertEquals(100 - 120, target.offset)
        assertEquals(1..3, target.window)
    }

    @Test
    fun beforeTheFirstLineTheFirstSitsJustBelowTheCentre() {
        val target = syncedTarget(five, current = NO_LINE, viewTop = 0, viewBottom = 200)
        assertEquals(100 - (0 - 10 - 20), target.offset)
        assertEquals(0..0, target.window)
    }

    @Test
    fun aViewportTooSmallForTheCurrentLineShowsNothing() {
        val target = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 30)
        assertEquals(IntRange.EMPTY, target.window)
    }

    @Test
    fun aShorterViewportMovesTheCentreUp() {
        val target = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 100)
        assertEquals(50 - 120, target.offset)
        assertEquals(2..2, target.window)
    }

    @Test
    fun linesReachingIntoTheTakenTopHideAndTheOthersStay() {
        val free = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 200)
        val taken = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 200, topTaken = 56)
        assertEquals(free.offset, taken.offset)
        assertEquals(1..3, free.window)
        assertEquals(2..3, taken.window)
    }

    @Test
    fun theCurrentLineMovesOnlyAsFarAsTheTakenTopAsks() {
        val target = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 140, topTaken = 56)
        assertEquals(56 - 100, target.offset)
        assertEquals(2..2, target.window)
    }

    @Test
    fun theCurrentLineShowsUnderTheTakenTopEvenWhereItDoesNotFit() {
        val target = syncedTarget(five, current = 2, viewTop = 0, viewBottom = 80, topTaken = 56)
        assertEquals(56 - 100, target.offset)
        assertEquals(2..2, target.window)
    }

    @Test
    fun beforeTheFirstLineTheTakenTopMovesNothing() = assertEquals(
        syncedTarget(five, current = NO_LINE, viewTop = 0, viewBottom = 200),
        syncedTarget(five, current = NO_LINE, viewTop = 0, viewBottom = 200, topTaken = 56),
    )

    @Test
    fun plainLyricsStartAtTheTopAndEndAtTheBottom() {
        assertEquals(0, plainTarget(five, progress = 0f, viewTop = 0, viewBottom = 120).offset)
        assertEquals(120 - 240, plainTarget(five, progress = 1f, viewTop = 0, viewBottom = 120).offset)
    }

    @Test
    fun plainLyricsMoveInWholeLineSteps() {
        assertEquals(0, plainTarget(five, progress = 0.4f, viewTop = 0, viewBottom = 120).offset)
        assertEquals(-50, plainTarget(five, progress = 0.42f, viewTop = 0, viewBottom = 120).offset)
        assertEquals(-50, plainTarget(five, progress = 0.8f, viewTop = 0, viewBottom = 120).offset)
        assertEquals(-100, plainTarget(five, progress = 0.84f, viewTop = 0, viewBottom = 120).offset)
        assertEquals(1..2, plainTarget(five, progress = 0.5f, viewTop = 0, viewBottom = 120).window)
    }

    @Test
    fun plainLyricsShorterThanTheViewportAreCentredAndStill() {
        val target = plainTarget(five, progress = 0.7f, viewTop = 0, viewBottom = 340)
        assertEquals(50, target.offset)
        assertEquals(0..4, target.window)
    }

    @Test
    fun theTrackFractionIsClampedAndZeroWithoutADuration() {
        assertEquals(0.25f, trackFraction(position = 30.0, duration = 120))
        assertEquals(1f, trackFraction(position = 130.0, duration = 120))
        assertEquals(0f, trackFraction(position = 30.0, duration = null))
        assertEquals(0f, trackFraction(position = 30.0, duration = 0))
    }

    @Test
    fun aRemoteMovesThroughTheLinesAndSeeksOnlyWhereSeekingIsPossible() {
        assertEquals(LyricsKey.PreviousLine, lyricsKeyOf(Key.DirectionUp, canSeek = true))
        assertEquals(LyricsKey.NextLine, lyricsKeyOf(Key.DirectionDown, canSeek = true))
        listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter).forEach { assertEquals(LyricsKey.Seek, lyricsKeyOf(it, canSeek = true)) }
        listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter).forEach { assertNull(lyricsKeyOf(it, canSeek = false)) }
    }

    @Test
    fun rightReachesTheTimingAndLeftIsNotTheLyricsOwn() {
        listOf(true, false).forEach {
            assertEquals(LyricsKey.Timing, lyricsKeyOf(Key.DirectionRight, canSeek = it))
            assertNull(lyricsKeyOf(Key.DirectionLeft, canSeek = it))
        }
    }

    @Test
    fun theHighlightStaysWithinTheLines() {
        assertEquals(3, movedLine(from = 4, by = -1, count = 6))
        assertEquals(0, movedLine(from = 0, by = -1, count = 6))
        assertEquals(5, movedLine(from = 5, by = 1, count = 6))
        assertEquals(0, movedLine(from = NO_LINE, by = 1, count = 6))
        assertEquals(0, movedLine(from = NO_LINE, by = -1, count = 6))
    }

    @Test
    fun focusedLyricsShowInFullWhereverTheyStand() =
        LyricsArrangement.entries.forEach { assertEquals(1f, lyricsAlpha(it, controlsShown = true, focused = true)) }

    @Test
    fun theTimingShowsOnlyWhileTheLyricsAreUsedAndSeen() {
        LyricsArrangement.entries.forEach { place ->
            assertFalse(timingShows(place, controlsShown = false, focused = false, touched = false))
            assertTrue(timingShows(place, controlsShown = true, focused = true, touched = false))
            assertTrue(timingShows(place, controlsShown = false, focused = false, touched = true))
        }
        assertFalse(timingShows(LyricsArrangement.UnderControls, controlsShown = true, focused = false, touched = true))
    }

    @Test
    fun sideButtonsMakeWayForFocusedLyricsOnlyInTheSamePlace() {
        assertFalse(sideButtonsShow(LyricsArrangement.UnderControls, controlsShown = true, lyricsFocused = true))
        assertTrue(sideButtonsShow(LyricsArrangement.UnderControls, controlsShown = true, lyricsFocused = false))
        assertTrue(sideButtonsShow(LyricsArrangement.BesideControls, controlsShown = true, lyricsFocused = true))
        assertTrue(sideButtonsShow(LyricsArrangement.AboveControls, controlsShown = true, lyricsFocused = true))
        LyricsArrangement.entries.forEach { assertFalse(sideButtonsShow(it, controlsShown = false, lyricsFocused = false)) }
    }

    @Test
    fun lyricsUnderTheControlsMakeWayAndLyricsBesideThemStayDimmed() {
        LyricsArrangement.entries.forEach { assertEquals(1f, lyricsAlpha(it, controlsShown = false)) }
        assertEquals(0f, lyricsAlpha(LyricsArrangement.UnderControls, controlsShown = true))
        assertTrue(lyricsAlpha(LyricsArrangement.BesideControls, controlsShown = true) in 0.3f..0.7f)
    }
}
