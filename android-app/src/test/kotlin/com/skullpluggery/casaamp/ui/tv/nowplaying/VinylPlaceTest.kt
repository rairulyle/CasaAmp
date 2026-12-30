package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.TurntablePlace
import com.skullpluggery.casaamp.theme.placeIn
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VinylPlaceTest {
    private val bars = Edges(top = 24.dp, bottom = 24.dp)
    private val phone = WindowLayout(411.dp, 914.dp, television = false, insets = bars)
    private val sideways = WindowLayout(914.dp, 411.dp, television = false, insets = Edges(start = 52.dp, top = 24.dp, end = 24.dp, bottom = 24.dp))
    private val unfolded = WindowLayout(701.dp, 841.dp, television = false, insets = bars)
    private val unfoldedSideways = WindowLayout(841.dp, 701.dp, television = false, insets = bars)
    private val laptop = unfolded.copy(hinge = Hinge(upright = false, start = 411.dp, end = 411.dp))
    private val book = unfoldedSideways.copy(hinge = Hinge(upright = true, start = 411.dp, end = 411.dp))
    private val touched = listOf(
        phone, sideways, unfolded, unfoldedSideways, laptop, book,
        WindowLayout(360.dp, 640.dp, television = false, insets = bars),
        WindowLayout(411.dp, 1005.dp, television = false, insets = Edges(top = 52.dp, bottom = 24.dp)),
        WindowLayout(1280.dp, 800.dp, television = false, insets = bars),
        WindowLayout(800.dp, 1280.dp, television = false, insets = bars),
    ).flatMap { listOf(it, it.copy(fontScale = 2f)) }.flatMap { if (it.holdsLyricsCard) listOf(it, it.withLyricsCard()) else listOf(it) }.filter { it.artShown }
    private val television = WindowLayout(960.dp, 540.dp, television = true)

    private val everywhere = touched + television

    /* The turntable's room, in the window's dp. */
    private fun WindowLayout.room() = when {
        deckInHalf -> Size(width.value / 2, height.value)
        laptop != null -> Size(width.value, laptop.start.value)
        book != null -> Size(book.start.value, height.value)
        artAbove -> Size(width.value, vinylHeight.value)
        else -> Size(artMaxWidth.value, height.value)
    }

    private fun WindowLayout.place(): TurntablePlace = vinylPlace.fit.placeIn(room(), Density(1f))

    private fun Rect.within(other: Rect) = other.inflate(0.5f).let { left >= it.left && top >= it.top && right <= it.right && bottom <= it.bottom }

    /* Of the turntable's room, what no bar and no cutout takes. */
    private fun WindowLayout.clear() = Rect(Offset.Zero, room()).let {
        Rect(maxOf(it.left, insets.start.value), insets.top.value, it.right, minOf(it.bottom, height.value - insets.bottom.value + lyricsCard.value))
    }

    @Test fun atMostOneSideOfTheTurntableLiesOutsideTheWindow() = everywhere.forEach { layout ->
        val whole = layout.place().plinth
        val outside = listOf(whole.left < 0f, whole.top < 0f, whole.right > layout.width.value, whole.bottom > layout.height.value)
        assertEquals(listOf(!layout.artAbove, layout.artAbove, false, false), outside, "$whole in $layout")
    }

    @Test fun aPlatterIsCutOnlyOnTheSideWhereThePlinthIs() = everywhere.forEach { layout ->
        val platter = layout.place().platter
        assertTrue(platter.right < layout.room().width && platter.bottom < layout.room().height, "$layout")
        assertTrue(if (layout.artAbove) platter.left > 0f else platter.top > 0f, "$layout")
    }

    @Test fun theArmAndTheLabelAreWholeAndClearOfTheSystemEverywhere() = everywhere.forEach { layout ->
        assertTrue(layout.place().arm.within(layout.clear()), "${layout.place().arm} in $layout")
        assertTrue(layout.place().label.within(layout.clear()), "${layout.place().label} in $layout")
    }

    @Test fun besideTheTextNothingButThePlinthLiesUnderTheStatusBar() =
        everywhere.filter { !it.artAbove }.forEach { assertTrue(it.place().platter.top >= it.insets.top.value - 0.5f, "$it") }

    @Test fun onATelevisionThePlinthIsAsHighAsTheScreenAndEndsInItsMiddle() {
        val plinth = television.place().plinth
        assertEquals(480f, plinth.right, 0.5f)
        assertEquals(12f, plinth.top, 0.5f)
        assertEquals(528f, plinth.bottom, 0.5f)
    }

    @Test fun aPhonesTurntableHasTheWindowsWidthWithTheCardAndWithout() = listOf(phone, phone.withLyricsCard()).forEach { layout ->
        assertTrue(layout.place().plinth.left < 20f, "${layout.place().plinth}")
    }
}
