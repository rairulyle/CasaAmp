package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Rect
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

    @Test fun theColumnStartsWhereItStoodAndEndsInItsPlace() {
        assertEquals(lyricsCardTakes, columnLift(taken = 0f, card = lyricsCardTakes))
        assertEquals(0.dp, columnLift(taken = 1f, card = lyricsCardTakes))
        assertEquals(-lyricsCardTakes, columnLift(taken = 1f, card = 0.dp))
        assertEquals(0.dp, columnLift(taken = 0f, card = 0.dp))
    }

    @Test fun whatIsMovedLiesOnItsTarget() {
        val at = Rect(10f, 20f, 110f, 120f)
        val to = Rect(-5f, 30f, 145f, 180f)
        val (scale, x, y) = moved(at, to)
        assertEquals(to, Rect(at.left * scale + x, at.top * scale + y, at.right * scale + x, at.bottom * scale + y))
        assertEquals(Triple(1f, 0f, 0f), moved(at, at))
    }

    @Test fun aTurntableBesideTheTextKeepsItsSizeWithTheCard() {
        val sideways = phone.copy(width = 914.dp, height = 411.dp)
        assertEquals(sideways.vinylPlace.modifier, sideways.withLyricsCard().vinylPlace.modifier)
    }
}
