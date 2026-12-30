package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class CardEaseTest {
    private val phone = WindowLayout(411.dp, 914.dp, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    @Test fun withoutItsCardTheWindowIsAsItWas() {
        assertEquals(phone, phone.withLyricsCard().withoutLyricsCard)
        assertEquals(phone, phone.withoutLyricsCard)
    }

    @Test fun theButtonsStandInOnePlaceWithLyricsAndWithout() {
        val sizes = listOf(320 to 568, 344 to 800, 360 to 640, 360 to 780, 360 to 840, 411 to 891, 416 to 657, 616 to 816, 816 to 616, 752 to 835, 914 to 411)
        sizes.flatMap { (width, height) -> listOf(1f, 1.3f).map { phone.copy(width = width.dp, height = height.dp, fontScale = it, textScale = SystemText(it)) } }.forEach { window ->
            /* Whether it has lyrics is no part of it: only whether a song can. */
            val layout = window.keepingCardRoom(canHaveLyrics = true, lyricsOn = true)
            assertEquals(window.holdsLyricsCard, layout.lyricsCard > 0.dp, "$window")
            assertEquals(window, window.keepingCardRoom(canHaveLyrics = true, lyricsOn = false))
            assertEquals(window, window.keepingCardRoom(canHaveLyrics = false, lyricsOn = true))
        }
    }

    @Test fun theColumnStartsWhereItStoodAndEndsInItsPlace() {
        assertEquals(lyricsCardTakes, columnLift(taken = 0f, card = lyricsCardTakes))
        assertEquals(0.dp, columnLift(taken = 1f, card = lyricsCardTakes))
        assertEquals(-lyricsCardTakes, columnLift(taken = 1f, card = 0.dp))
        assertEquals(0.dp, columnLift(taken = 0f, card = 0.dp))
    }

    @Test fun aTurntableBesideTheTextKeepsItsSizeWithTheCard() {
        val sideways = phone.copy(width = 914.dp, height = 411.dp)
        assertEquals(sideways.vinylPlace.modifier, sideways.withLyricsCard().vinylPlace.modifier)
        assertEquals(sideways.vinylPlace.fit, sideways.withLyricsCard().vinylPlace.fit)
    }
}
