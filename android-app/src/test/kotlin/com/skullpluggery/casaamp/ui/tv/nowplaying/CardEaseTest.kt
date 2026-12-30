package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class CardEaseTest {
    private val phone = WindowLayout(411.dp, 914.dp, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    @Test fun withoutItsCardTheWindowIsAsItWas() {
        assertEquals(phone, phone.withLyricsCard().withoutLyricsCard)
        assertEquals(phone, phone.withoutLyricsCard)
    }

    @Test fun theCardsRoomStaysForTheTracksWithoutLyrics() {
        val room = CardRoom()
        assertEquals(false, room.kept(card = false, canStand = true), "nothing is kept free before a track had lyrics")
        assertEquals(true, room.kept(card = true, canStand = true))
        assertEquals(true, room.kept(card = false, canStand = true), "Next stays under the finger")
        assertEquals(false, room.kept(card = false, canStand = false), "the lyrics are off, or the window is too low")
        assertEquals(false, room.kept(card = false, canStand = true))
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
