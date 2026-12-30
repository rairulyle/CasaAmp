package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsKeysTest {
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
}
