package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PagePullTest {
    private fun pull(follows: Boolean) = PagePull().apply {
        linesFollow = follows
        touch(down = true)
    }

    @Test fun aPullDownOverLinesThatFollowTheSongTakesThePage() {
        val pull = pull(follows = true)
        assertTrue(pull.takesBefore(12f))
        assertTrue(pull.takesBefore(-5f), "the page follows the finger back up too")
        assertTrue(pull.letGo())
        assertFalse(pull.taken)
    }

    @Test fun aPullUpScrollsAndSoDoesTheWayBackDown() {
        val pull = pull(follows = true)
        assertFalse(pull.takesBefore(-12f))
        assertFalse(pull.takesBefore(12f))
        assertTrue(pull.scrolls)
        assertFalse(pull.letGo())
    }

    @Test fun someoneWhoReadsElsewhereScrollsUntilTheLinesAreAtTheirTop() {
        val pull = pull(follows = false)
        assertFalse(pull.takesBefore(12f))
        assertFalse(pull.takesAfter(scrolled = 12f, left = 0f))
        assertFalse(pull.takesBefore(12f))
        assertTrue(pull.takesAfter(scrolled = 0f, left = 12f))
        assertTrue(pull.takesBefore(12f))
    }

    @Test fun pastTheLastLineNothingIsTaken() {
        val pull = pull(follows = false)
        pull.takesBefore(-12f)
        assertFalse(pull.takesAfter(scrolled = 0f, left = -12f))
    }

    @Test fun aMouseWheelScrolls() {
        val pull = PagePull().apply { linesFollow = true }
        assertFalse(pull.takesBefore(12f))
        pull.touch(down = true)
        pull.touch(down = false)
        assertFalse(pull.takesBefore(12f))
    }

    @Test fun everyTouchDecidesAnew() {
        val pull = pull(follows = true)
        pull.takesBefore(-12f)
        pull.touch(down = true)
        assertFalse(pull.scrolls)
        assertEquals(true, pull.takesBefore(12f))
    }
}
