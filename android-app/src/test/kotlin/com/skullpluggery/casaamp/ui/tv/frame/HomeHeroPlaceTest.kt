package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.UnderBars
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeHeroPlaceTest {
    @Test fun theHeroIsInViewUntilItsButtonReachesTheBar() {
        assertTrue(heroInView(height = 1000, controls = 200, scrolled = 0, viewport = 1800))
        assertTrue(heroInView(height = 1000, controls = 200, scrolled = 800, viewport = 1800))
        assertFalse(heroInView(height = 1000, controls = 200, scrolled = 801, viewport = 1800))
    }

    @Test fun aHeroWhoseButtonIsStillUnderTheEdgeIsNotInView() {
        assertFalse(heroInView(height = 1000, controls = 200, scrolled = 0, viewport = 900))
        assertTrue(heroInView(height = 1000, controls = 200, scrolled = 100, viewport = 900))
    }

    @Test fun aTvsHeroHoldsItsWordsAndItsButton() {
        val tv = WindowLayout(960.dp, 540.dp, television = true)
        val words = tv.lineOf(CasaType.body) * 2 + tv.lineOf(CasaType.trackTitle) + CasaSpace.small / 2 + PlayedLineHeight
        val underBar = CasaSpace.edgeVertical + BarHeight + BarGap
        assertTrue(words + controlsHeight <= tv.homeHeroItemHeight(above = underBar + ScrollRoom))
    }

    @Test fun aTvsArtistHasTheWordsAndTheButtonsInTheSameHeight() {
        val tv = WindowLayout(960.dp, 540.dp, television = true)
        val words = tv.lineOf(CasaType.body) * 2 + tv.lineOf(tv.heroTitleStyle) + CasaSpace.small / 2 + PlayedLineHeight
        val underBar = CasaSpace.edgeVertical + BarHeight + BarGap
        assertTrue(words <= tv.homeHeroItemHeight(above = underBar + ScrollRoom) - controlsHeight)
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

    @Test fun aPageGoesOnUnderEveryBarButNotUnderATitleNorAKeyboard() {
        val phone = WindowLayout(411.dp, 914.dp, television = false)
        assertEquals(UnderBars(top = 0.dp, bottom = 160.dp), underBars(phone, topBar = 100.dp, bottomBars = 160.dp, keyboard = false))
        assertEquals(UnderBars(), underBars(phone, topBar = 100.dp, bottomBars = 160.dp, keyboard = true))
        listOf(WindowLayout(914.dp, 411.dp, television = false), WindowLayout(960.dp, 540.dp, television = true)).forEach {
            assertEquals(UnderBars(top = 100.dp), underBars(it, topBar = 100.dp, bottomBars = 0.dp, keyboard = false), "$it")
        }
    }
}
