package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.TurntablePlace
import com.skullpluggery.casaamp.theme.placeIn
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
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
    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)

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

    /* Of the section, what no bar and no cutout takes. The arm may stand in the gap to the column under it. */
    private fun WindowLayout.clear() = Rect(maxOf(0f, insets.start.value), insets.top.value, room().width, room().height + if (artAbove && laptop == null) 8f else 0f)

    @Test fun theArmIsWholeAndClearOfTheSystemEverywhere() = everywhere.forEach { layout ->
        assertTrue(layout.place().arm.within(layout.clear()), "${layout.place().arm} in $layout")
    }

    @Test fun theRecordIsLargerThanItsSectionEverywhere() = everywhere.forEach { layout ->
        val section = layout.clear().copy(left = 0f)
        assertTrue(layout.place().record.width > section.minDimension, "${layout.place().record} in $layout")
    }

    @Test fun onATelevisionTheRecordIsAsLargeAsOnAPhoneForItsSection() {
        assertEquals(1.26f, television.place().record.width / 480f, 0.01f, "a little smaller, for the handle over the arm")
        assertEquals(1.35f, phone.withLyricsCard().place().record.width / 411f, 0.02f)
        assertEquals(1.35f, phone.place().record.width / 411f, 0.01f)
    }

    @Test fun aPhonesRecordRunsOffAtTheLeftAndTheTopAndNotTowardsTheText() = listOf(phone, phone.withLyricsCard()).forEach { layout ->
        val record = layout.place().record
        assertTrue(record.left < 0f && record.top < 0f && record.right < 411f && record.bottom < layout.height.value * 0.65f, "$record")
    }

    @Test fun onATelevisionTheRecordRunsOffOnThreeSides() {
        val record = television.place().record
        assertTrue(record.left < 0f && record.top < 0f && record.bottom > 540f, "$record")
    }

    @Test fun besideTheTextTheSheetsHandleIsClearOfTheArm() = everywhere.filter { !it.artAbove }.forEach { layout ->
        val arm = layout.place().arm
        assertTrue(arm.right <= (layout.width / 2 - handleLength / 2).value || arm.top >= (layout.handleTop + handleBottom).value, "$arm in $layout")
    }

    /* The arm goes from its base at the upper right to its head at the lower left. */
    @Test fun theHighestPillBesideTheTitleStandsClearOfTheArm() {
        val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
        listOf(320 to 568, 344 to 800, 360 to 640, 360 to 780, 360 to 840, 411 to 891, 416 to 657, 616 to 816, 701 to 841).forEach { (width, height) ->
            listOf(1f, 1.3f).map { WindowLayout(width.dp, height.dp, television = false, insets = bars, fontScale = it, textScale = SystemText(it)) }.flatMap { listOf(it, it.withLyricsCard()) }.filter { it.artShown }.forEach { layout ->
                val plan = columnPlan(NowPlayingLook.VINYL, music, layout)
                if (plan.place != PrimaryPlace.StackBeside) return@forEach
                val under = layout.edges.bottom + layout.timesHeight + ProgressBarHeight + plan.gap + if (plan.qualityBelow) plan.gap + layout.qualityHeight else 0.dp
                val top = (layout.height - under - stackHeight(MOST_PILLS)).value
                val left = (layout.width - layout.textEdges.end - PillsWidth).value
                val arm = layout.place().arm
                val along = ((top - arm.top) / arm.height).coerceIn(0f, 1f)
                assertTrue(top >= arm.bottom || arm.right - arm.width * along <= left - 16f, "a pill at $left, $top on $arm in $layout")
            }
        }
    }

    @Test fun noPillStandsOnTheArm() {
        val high = WindowLayout(360.dp, 1160.dp, television = false, insets = bars)
        listOf(high, high.withLyricsCard()).forEach { layout ->
            assertTrue(layout.vinylOverPills != null)
            assertTrue(layout.place().arm.bottom <= (layout.vinylHeight + stackGap).value, "$layout")
        }
    }
}
