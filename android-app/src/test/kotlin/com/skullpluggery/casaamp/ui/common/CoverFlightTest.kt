package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverFlightTest {
    private val album = "library://album/3"
    private val opened = OpenedCards()

    @Test fun withoutACardThatOpenedItAPageOnlySlides() = assertFalse(opened.isFrom(album, 1))

    @Test fun onlyTheCardThatWasPressedHasTheCoverOfItsPage() {
        opened.opened(album, 1)
        assertTrue(opened.isFrom(album, 1))
        assertFalse(opened.isFrom(album, 2))
        assertFalse(opened.isFrom("library://album/4", 1))
    }

    @Test fun anotherCardOfTheSameItemTakesOver() {
        opened.opened(album, 1)
        opened.opened(album, 2)
        assertFalse(opened.isFrom(album, 1))
        assertTrue(opened.isFrom(album, 2))
    }

    @Test fun everyPageOnTheWayBackKeepsItsOwnCard() {
        opened.opened(album, 1)
        opened.opened("library://artist/3", 2)
        assertTrue(opened.isFrom(album, 1))
    }

    @Test fun aPictureHasAsMuchOfTheHerosLookAsItHasGrown() {
        assertEquals(0f, partOfWay(150f, card = 150, hero = 1080))
        assertEquals(0.5f, partOfWay(615f, card = 150, hero = 1080))
        assertEquals(1f, partOfWay(1080f, card = 150, hero = 1080))
        assertEquals(1f, partOfWay(1100f, card = 150, hero = 1080))
        assertEquals(0f, partOfWay(140f, card = 150, hero = 1080))
    }
}
