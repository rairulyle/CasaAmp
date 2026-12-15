package com.skullpluggery.casaamp.core.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals

class LrcTest {
    @Test fun parsesTwoAndThreeDigitFractions() {
        val text = "[00:12.5]a\n[00:12.50]b\n[00:12.345]c\n[01:02]d\n[1:03.25]e\n[01:04:75]f"
        assertEquals(listOf(12_345L, 12_500L, 12_500L, 62_000L, 63_250L, 64_750L), parseLrc(text).map { it.timeMs })
    }

    @Test fun oneLinePerTimestamp() = assertEquals(
        listOf(LyricLine(10_000, "La la"), LyricLine(50_000, "La la")),
        parseLrc("[00:10.00][00:50.00]La la"),
    )

    @Test fun appliesOffsetTag() {
        assertEquals(listOf(9_500L), parseLrc("[offset:+500]\n[00:10.00]x").map { it.timeMs })
        assertEquals(listOf(10_500L), parseLrc("[offset:-500]\n[00:10.00]x").map { it.timeMs })
        assertEquals(listOf(0L), parseLrc("[offset:+5000]\n[00:01.00]x").map { it.timeMs })
    }

    @Test fun ignoresMetadataTags() = assertEquals(
        listOf(LyricLine(1_000, "first")),
        parseLrc("[ti:Kettle Weather]\n[ar:Hollin Vey]\n[al:Copper Hours]\n[by:someone]\n[length:03:20]\n[00:01.00]first"),
    )

    @Test fun sortsLines() = assertEquals(
        listOf("one", "two", "three"),
        parseLrc("[00:20.00]three\n[00:05.00]one\n[00:10.00]two").map { it.text },
    )

    @Test fun keepsEmptyLinesAsGaps() = assertEquals(
        listOf(LyricLine(1_000, "sung"), LyricLine(4_000, ""), LyricLine(9_000, "again")),
        parseLrc("[00:01.00]sung\n[00:04.00]\n[00:09.00]  again  "),
    )

    @Test fun dropsUntimedLines() = assertEquals(
        listOf(LyricLine(2_000, "timed")),
        parseLrc("a heading\n[00:02.00]timed\n\nfooter"),
    )

    @Test fun handlesCrLfAndBom() = assertEquals(
        listOf(LyricLine(1_000, "one"), LyricLine(2_000, "two")),
        parseLrc("\uFEFF[00:01.00]one\r\n[00:02.00]two\r\n"),
    )

    @Test fun garbageGivesEmptyList() {
        assertEquals(emptyList(), parseLrc(""))
        assertEquals(emptyList(), parseLrc("just words\nand more words"))
        assertEquals(emptyList(), parseLrc("[aa:bb]x\n[00]y\n[:12]z\n[12:]w"))
    }

    @Test fun absurdNumbersAreDroppedNotThrown() = assertEquals(
        listOf(LyricLine(1_000, "ok")),
        parseLrc("[99999999999999999999:00.00]huge\n[00:01.00]ok\n[00:02.00][99999999999999999999999:00]mixed\n[offset:99999999999999999999]"),
    )

    @Test fun inlineWordTagsAreStripped() = assertEquals(
        listOf(LyricLine(1_000, "Hello there friend")),
        parseLrc("[00:01.00]<00:01.00>Hello <00:01.50>there <00:02.250>friend<00:03.00>"),
    )

    @Test fun longFractionsAreTruncated() = assertEquals(
        listOf(1_234L, 2_999L),
        parseLrc("[00:01.23456]a\n[00:02.9999]b").map { it.timeMs },
    )

    @Test fun currentLineIndexMatchesAScanOverManyLines() {
        val lines = (0 until 300).map { LyricLine(it / 3 * 1_000L + (it % 3) * 250L * (it % 2), "line $it") }
            .sortedBy { it.timeMs }
        (-500L..102_000L step 125).forEach { position ->
            assertEquals(lines.indexOfLast { it.timeMs <= position }, currentLineIndex(lines, position), "at $position")
        }
    }

    @Test fun currentLineIndexBoundaries() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c"))
        assertEquals(-1, currentLineIndex(lines, 999))
        assertEquals(0, currentLineIndex(lines, 1_000))
        assertEquals(0, currentLineIndex(lines, 4_999))
        assertEquals(1, currentLineIndex(lines, 5_000))
        assertEquals(2, currentLineIndex(lines, 60_000))
        assertEquals(-1, currentLineIndex(emptyList(), 0))
    }

    @Test fun lyricsOfPrefersSynced() = assertEquals(
        Lyrics.Synced(listOf(LyricLine(1_000, "timed"))),
        lyricsOf(lrc = "[00:01.00]timed", plain = "timed"),
    )

    @Test fun lyricsOfFindsLrcInThePlainField() = assertEquals(
        Lyrics.Synced(listOf(LyricLine(3_000, "hidden"))),
        lyricsOf(lrc = null, plain = "[00:03.00]hidden"),
    )

    @Test fun lyricsOfPlainWhenNoTimestamps() {
        assertEquals(Lyrics.Plain("first line\nsecond line"), lyricsOf(lrc = null, plain = "\n first line\nsecond line \n"))
        assertEquals(Lyrics.Plain("words only"), lyricsOf(lrc = "words only", plain = "  "))
    }

    @Test fun lyricsOfNoneWhenBlank() {
        assertEquals(Lyrics.None, lyricsOf(null, null))
        assertEquals(Lyrics.None, lyricsOf(" ", "\n"))
    }
}
