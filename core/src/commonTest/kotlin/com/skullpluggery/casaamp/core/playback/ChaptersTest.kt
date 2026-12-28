package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.Chapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChaptersTest {
    private val chapters = listOf(Chapter(1, "One", 0.0), Chapter(2, "Two", 600.4), Chapter(3, "Three", 1_200.0))

    @Test fun theChapterIsTheLastThatHasBegun() {
        assertEquals("One", chapters.at(0.0)?.name)
        assertEquals("One", chapters.at(590.0)?.name)
        assertEquals("Two", chapters.at(601.0)?.name)
        assertEquals("Three", chapters.at(9_999.0)?.name)
        assertNull(emptyList<Chapter>().at(10.0))
        assertNull(listOf(Chapter(1, "Late", 60.0)).at(10.0))
    }

    @Test fun aChapterTheServerStartsAMomentEarlyIsThatChapter() {
        assertEquals("Three", chapters.at(1_199.0)?.name)
        assertNull(chapters.nextStart(1_199.0))
        assertEquals(601, chapters.previousStart(1_199.0))
    }

    @Test fun nextLandsInTheNextChapterAndNowhereAfterTheLast() {
        assertEquals(601, chapters.nextStart(10.0))
        assertEquals(1_200, chapters.nextStart(601.0))
        assertNull(chapters.nextStart(1_300.0))
        assertNull(emptyList<Chapter>().nextStart(10.0))
    }

    @Test fun previousStartsTheChapterAgainOrGoesToTheOneBefore() {
        assertEquals(601, chapters.previousStart(700.0))
        assertEquals(0, chapters.previousStart(602.0))
        assertEquals(0, chapters.previousStart(300.0))
        assertNull(chapters.previousStart(3.0))
    }

    @Test fun anItemWithoutChaptersStartsAgain() {
        assertEquals(0, emptyList<Chapter>().previousStart(300.0))
        assertNull(emptyList<Chapter>().previousStart(3.0))
    }
}
