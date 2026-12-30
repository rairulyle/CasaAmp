package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeHeroPlaceTest {
    @Test fun theHeroIsInViewUntilItsButtonHasFaded() {
        assertTrue(heroInView(height = 1000, scrolled = 0, viewport = 1800))
        assertTrue(heroInView(height = 1000, scrolled = 399, viewport = 1800))
        assertFalse(heroInView(height = 1000, scrolled = 400, viewport = 1800))
        assertEquals(0f, heroTextAlpha(height = 1000, scrolled = 400))
    }

    @Test fun aHeroWhoseButtonIsStillUnderTheEdgeIsNotInView() {
        assertFalse(heroInView(height = 1000, scrolled = 0, viewport = 900))
        assertTrue(heroInView(height = 1000, scrolled = 100, viewport = 900))
    }

    @Test fun aTvsHeroHoldsItsWordsAndItsButton() {
        val tv = WindowLayout(960.dp, 540.dp, television = true)
        val words = tv.lineOf(CasaType.body) * 2 + tv.lineOf(CasaType.trackTitle) + CasaSpace.small + PlayedLineHeight
        val underBar = CasaSpace.edgeVertical + BarItemHeight + BarGap
        assertTrue(words + controlsHeight <= tv.homeHeroItemHeight(above = underBar + ScrollRoom))
    }

    @Test fun leftAndRightTurnThePagesAndStopAtTheirEnds() {
        assertEquals(1, heroPageTo(page = 0, pages = 6, Key.DirectionRight))
        assertEquals(4, heroPageTo(page = 5, pages = 6, Key.DirectionLeft))
        assertEquals(0, heroPageTo(page = 0, pages = 6, Key.DirectionLeft))
        assertEquals(5, heroPageTo(page = 5, pages = 6, Key.DirectionRight))
        assertEquals(0, heroPageTo(page = 0, pages = 1, Key.DirectionRight))
    }

    @Test fun everyOtherKeyIsLeftToTheScreen() =
        listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter, Key.Back, Key.MediaPlayPause).forEach { assertNull(heroPageTo(page = 1, pages = 6, it)) }

    @Test fun theListKeepsItsPlaceWhetherOrNotThereIsACompactPlayer() = listOf(1f, 1.5f, 2f).forEach { scale ->
        val phone = WindowLayout(411.dp, 914.dp, television = false, fontScale = scale, textScale = SystemText(scale))
        val without = destinationsRoom(phone)
        assertEquals(0.dp, roomUnderPlayer(phone, bottomBar = without))
        assertEquals(playerRoom(phone), roomUnderPlayer(phone, bottomBar = without + playerRoom(phone)))
        assertEquals(0.dp, roomUnderPlayer(phone, bottomBar = 0.dp))
    }
}
