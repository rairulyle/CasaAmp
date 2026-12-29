package com.skullpluggery.casaamp.core.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals

private val song = Lyrics.Synced(listOf(LyricLine(2_000, "one"), LyricLine(6_000, "two"), LyricLine(9_000, ""), LyricLine(15_000, "three")))

class LyricsBriefTest {
    private fun at(positionMs: Long, lyrics: Lyrics = song, shiftMs: Int = 0) = lyricsBriefAt(lyrics, positionMs, shiftMs)

    @Test
    fun theCurrentLineShowsUntilTheNextOne() {
        assertEquals(LyricsBrief.Line(0), at(2_000))
        assertEquals(LyricsBrief.Line(0), at(5_999))
        assertEquals(LyricsBrief.Line(1), at(6_000))
    }

    @Test
    fun theLastLineStaysToTheEnd() = assertEquals(LyricsBrief.Line(3), at(500_000))

    @Test
    fun aLineWithoutWordsIsABreakUntilTheNextLine() = assertEquals(LyricsBrief.Break(2, fromMs = 9_000, toMs = 15_000), at(10_000))

    @Test
    fun aBreakAtTheEndHasNoEnd() =
        assertEquals(LyricsBrief.Break(1, fromMs = 5_000, toMs = null), at(6_000, Lyrics.Synced(listOf(LyricLine(1_000, "one"), LyricLine(5_000, "")))))

    @Test
    fun aShortIntroShowsTheFirstLineAndALongOneIsABreak() {
        assertEquals(LyricsBrief.Line(0), at(0))
        assertEquals(LyricsBrief.Break(-1, fromMs = 0, toMs = 8_000), at(1_000, Lyrics.Synced(listOf(LyricLine(8_000, "one")))))
    }

    @Test
    fun theListenersTimingMovesTheLines() {
        assertEquals(LyricsBrief.Line(0), at(6_500, shiftMs = 1_000))
        assertEquals(LyricsBrief.Line(1), at(5_000, shiftMs = -1_000))
        assertEquals(LyricsBrief.Break(2, fromMs = 10_000, toMs = 16_000), at(10_000, shiftMs = 1_000))
    }

    @Test
    fun plainLyricsHaveNoCurrentLine() = assertEquals(LyricsBrief.Unsynced, at(10_000, Lyrics.Plain("one\ntwo")))

    @Test
    fun lyricsNotThereYetAreLoading() = assertEquals(LyricsBrief.Loading, at(10_000, Lyrics.None))

    @Test
    fun onlyMusicWithLyricsHasThem() {
        assertEquals(true, lyricsOffered(music = true, wanted = true, present = true))
        assertEquals(false, lyricsOffered(music = true, wanted = true, present = false))
        assertEquals(false, lyricsOffered(music = true, wanted = false, present = true))
        assertEquals(false, lyricsOffered(music = false, wanted = true, present = true))
    }
}
