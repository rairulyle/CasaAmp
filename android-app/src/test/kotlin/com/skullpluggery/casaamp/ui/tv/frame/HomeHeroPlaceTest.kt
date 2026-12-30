package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test fun theListKeepsItsPlaceWhetherOrNotThereIsACompactPlayer() = listOf(1f, 1.5f, 2f).forEach { scale ->
        val phone = WindowLayout(411.dp, 914.dp, television = false, fontScale = scale, textScale = SystemText(scale))
        val without = destinationsRoom(phone)
        assertEquals(0.dp, roomUnderPlayer(phone, bottomBar = without))
        assertEquals(playerRoom(phone), roomUnderPlayer(phone, bottomBar = without + playerRoom(phone)))
        assertEquals(0.dp, roomUnderPlayer(phone, bottomBar = 0.dp))
    }
}
