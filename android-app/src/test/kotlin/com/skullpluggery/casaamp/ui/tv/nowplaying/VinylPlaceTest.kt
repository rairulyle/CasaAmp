package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.TurntablePlace
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Folds
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VinylPlaceTest {
    private val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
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
    ).plus(Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra).flatMap { listOf(it, it.copy(fontScale = 2f)) }.flatMap { if (it.holdsLyricsCard(NowPlayingLook.VINYL)) listOf(it, it.withLyricsCard()) else listOf(it) }.filter { if (it.artAbove && it.laptop == null) it.vinylAbove else it.artShown }
    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)

    private val everywhere = touched + television

    private fun WindowLayout.place(): TurntablePlace = vinylPlace.turntable(Density(1f))

    private fun Rect.within(other: Rect) = other.inflate(0.5f).let { left >= it.left && top >= it.top && right <= it.right && bottom <= it.bottom }

    /* Of the section, what no bar and no cutout takes. */
    private fun WindowLayout.clear() = Rect(maxOf(0f, insets.start.value), insets.top.value, vinylPlace.section.width.value, vinylPlace.section.height.value)

    @Test fun theArmIsWholeAndClearOfTheSystemEverywhere() = everywhere.forEach { layout ->
        assertTrue(layout.place().arm.within(layout.clear()), "${layout.place().arm} in $layout")
    }

    private val phones = listOf(320 to 568, 344 to 800, 360 to 640, 360 to 780, 360 to 840, 411 to 891, 411 to 914, 448 to 997)
        .map { (width, height) -> WindowLayout(width.dp, height.dp, television = false, insets = bars) }.plus(listOf(Folds.cover, Folds.ultraCover))
        .flatMap { listOf(it, it.copy(fontScale = 1.3f, textScale = SystemText(1.3f))) }
        .map { it.keepingCardRoom(NowPlayingLook.VINYL, canHaveLyrics = true, lyricsOn = true) }

    private fun WindowLayout.deck(actions: List<PlayerAction> = music) = vinylDeck(primaryPlace(NowPlayingLook.VINYL, actions, this))

    private val steps = listOf(0f, 0.25f, 0.6f, 1f)

    /* Wherever it is on its way between the buttons' two states. */
    private fun WindowLayout.ways() = deck().let { deck -> steps.map { deck.turntable(it, Density(1f)) } }

    @Test fun theArmStaysWholeWhileTheTurntableGrows() = (everywhere + phones).forEach { layout ->
        val clear = layout.clear().let { it.copy(right = layout.deck().grown.section.width.value) }
        layout.ways().forEach { assertTrue(it.arm.within(clear), "${it.arm} in $clear of $layout") }
    }

    @Test fun withoutTheButtonsTheRecordIsNeverSmallerAndKeepsItsLabelInTheWindow() = (everywhere + phones).forEach { layout ->
        val sizes = layout.ways().map { it.record.width }
        assertEquals(sizes.sorted(), sizes, "$layout")
        assertTrue(layout.ways().last().label.center.x > 0f, "$layout")
    }

    @Test fun theRecordGrowsWhereTheButtonsLeaveItRoom() {
        fun growth(layout: WindowLayout) = layout.ways().let { it.last().record.width / it.first().record.width }
        listOf(phones.first { it.width == 411.dp }, Folds.ultraCover, Folds.ultraUpright, WindowLayout(800.dp, 1280.dp, television = false, insets = bars)).forEach {
            assertTrue(growth(it) > 1.04f, "${growth(it)} in $it")
        }
        listOf(laptop, book, sideways, Folds.ultraWide, Folds.wide, television, WindowLayout(1280.dp, 800.dp, television = false, insets = bars)).forEach { assertEquals(1f, growth(it), 1e-3f, "$it") }
    }

    @Test fun theArmAndTheRecordHaveOneScaleEverywhere() {
        val ratios = (everywhere + phones).flatMap { it.ways() + it.place() }.map { it.run { arm.height / record.height } }
        assertEquals(ratios.min(), ratios.max(), 1e-3f)
    }

    @Test fun theRecordIsMuchWiderThanEveryPhoneAndRunsOffAtTheLeftAndTheTop() = phones.forEach { layout ->
        val record = layout.place().record
        val wide = record.width / layout.width.value
        assertTrue(wide in 1f..1.36f, "$wide in $layout")
        assertTrue(record.left < 0f && record.top < layout.insets.top.value && record.right < layout.width.value, "$record in $layout")
    }

    @Test fun besideTheTextTheRecordIsWiderThanItsSection() = everywhere.filter { !it.artAbove }.forEach { layout ->
        assertTrue(layout.place().record.width > layout.clear().copy(left = 0f).minDimension, "${layout.place().record} in $layout")
    }

    @Test fun onAWideUprightWindowTheRecordTakesMoreThanHalfOfTheHeight() = listOf(unfolded, Folds.upright, Folds.ultraUpright).forEach { layout ->
        assertTrue(layout.place().record.height > layout.height.value * 0.6f, "${layout.place().record} in $layout")
    }

    @Test fun onATelevisionTheRecordRunsOffOnThreeSides() {
        val record = television.place().record
        assertTrue(record.left < 0f && record.top < 0f && record.bottom > 540f, "$record")
    }

    @Test fun besideTheTextTheSheetsHandleIsClearOfTheArm() = everywhere.filter { !it.artAbove }.forEach { layout ->
        val arm = layout.place().arm
        assertTrue(arm.right <= (layout.width / 2 - handleLength / 2).value || arm.top >= (layout.handleTop + handleBottom).value, "$arm in $layout")
    }

    /* At rest the arm hangs down at the right, and while music plays its head goes over the record. */
    @Test fun noPillStandsOnTheArmWhereverItIs() {
        (touched + phones).filter { it.artAbove && it.laptop == null }.forEach { layout ->
            listOf(music, PlayerAction.entries).forEach { actions ->
                val plan = columnPlan(NowPlayingLook.VINYL, actions, layout)
                val top = layout.height - layout.edges.bottom - layout.blockHeight(plan.place, plan.words, plan.speaker, plan.qualityBelow)
                assertTrue(top.value >= layout.place().arm.bottom, "a pill at $top on ${layout.place().arm} in $layout")
                assertTrue(top.value >= layout.place().label.center.y, "$layout")
            }
        }
    }
}
