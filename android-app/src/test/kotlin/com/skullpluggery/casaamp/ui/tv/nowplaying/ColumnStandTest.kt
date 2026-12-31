package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Folds
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ColumnStandTest {
    private val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)
    private val tablet = touched(1280.dp, 800.dp)
    private val roomy = listOf(television, tablet, Folds.ultraWide, Folds.wide, Folds.ultraUpright, Folds.upright)
    private val tight = listOf(320 to 568, 360 to 640, 411 to 914, 914 to 411, 800 to 1280).map { (width, height) -> touched(width.dp, height.dp) } + listOf(Folds.ultraCover, Folds.cover, Folds.laptop)
    private val every = (roomy + tight + Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra).flatMap { window -> listOf(1f, 1.3f).map { window.copy(fontScale = it, textScale = SystemText(it)) } }

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    private class Case(window: WindowLayout, val look: NowPlayingLook, actions: List<PlayerAction>) {
        val layout = window.keepingCardRoom(look, canHaveLyrics = true, lyricsOn = true)
        val plan = columnPlan(look, actions, layout)
        val deck = layout.vinylDeck.takeIf { look == NowPlayingLook.VINYL && layout.vinylShown }
        val stand = ColumnStand(layout, plan, look, deck)
        val short = stand.wordsMost - 40.dp
        val lyrics = layout.lyricsCard > 0.dp
        val said = "$look ${plan.place} in $layout"

        fun at(rest: Float, taken: Float = if (lyrics) 1f else 0f, words: Dp = short) = stand.at(rest, taken, words)
        fun card(rest: Float, words: Dp = short) = stand.card(rest, 1f, words)
    }

    private fun cases(windows: List<WindowLayout>, looks: List<NowPlayingLook> = NowPlayingLook.entries) =
        windows.flatMap { window -> looks.flatMap { look -> listOf(music, PlayerAction.entries).map { Case(window, look, it) } } }

    @Test fun theLyricsHaveRoomOnlyBesideTheArtworkWhereThereIsMuch() {
        cases(roomy).forEach { assertTrue(it.stand.lyricsFill, it.said) }
        cases(tight).forEach { assertFalse(it.stand.lyricsFill, it.said) }
    }

    @Test fun whereTheLyricsFillTheyRunFromUnderTheTextToTheWindowsEnd() = cases(roomy).forEach {
        assertEquals(wordsTop(it.layout), it.at(rest = 0f).words, it.said)
        assertEquals(wordsTop(it.layout), it.at(rest = 1f).words, it.said)
        assertTrue(it.card(0f).run { bottom - top } >= 68.dp, it.said)
        assertEquals(it.layout.height - it.layout.withoutLyricsCard.edges.bottom, it.card(0f).bottom)
    }

    @Test fun inAnyOtherWindowTheCardKeepsItsOneLineAndItsPlace() = cases(tight).filter { it.lyrics }.forEach { case ->
        listOf(0f, 0.5f, 1f).forEach { rest ->
            val card = case.card(rest)
            assertEquals(lyricsCardRoom + case.layout.withoutLyricsCard.insets.bottom, card.bottom - card.top, case.said)
        }
    }

    @Test fun theTitleStandsRightUnderTheRowOfButtonsWhateverItsLength() = cases(every, listOf(NowPlayingLook.VINYL)).filter { it.plan.place == PrimaryPlace.PillRow }.forEach { case ->
        listOf(case.short, case.stand.wordsMost).forEach { words ->
            val at = case.at(rest = 0f, words = words)
            assertEquals((at.buttons + pillSize.height + pillRowGap).value, at.words.value, 0.01f, case.said)
        }
    }

    @Test fun aStationsLineStandsAGapUnderItsNameWithoutABarsRoom() = every.forEach { layout ->
        val (song, station) = listOf(true, false).map { columnPlan(NowPlayingLook.VINYL, listOf(PlayerAction.PLAY_PAUSE), layout, timed = it) }
        val column = layout.columnIn(song.place)
        assertEquals((playbackHeight(song, column) - song.gap - ProgressBarHeight + station.times.gap).value, playbackHeight(station, column).value, 0.01f, "$layout")
    }

    @Test fun nothingOfTheColumnLiesOnAnotherPart() = cases(every).forEach { case ->
        listOf(case.short, case.stand.wordsMost).forEach { words ->
            val at = case.at(rest = 0f, words = words)
            val end = at.playback + playbackHeight(case.plan, case.layout.columnIn(case.plan.place))
            assertEquals(at.playback.value, (at.words + words).value, 0.01f, case.said)
            assertTrue(end <= (if (case.lyrics) at.card else case.layout.height - case.layout.edges.bottom) + 1.dp, case.said)
            if (case.lyrics) assertTrue(at.words + words <= at.card + 0.01.dp && case.at(rest = 1f, words = words).run { this.words + words <= card + 0.01.dp }, case.said)
        }
    }

    @Test fun atTheColumnsEndTheRowUnderTheBarNeverMovesForATitle() = cases(every, listOf(NowPlayingLook.COVER)).filter { !it.stand.lyricsFill }.forEach { case ->
        listOf(0f, 1f).forEach { taken -> assertEquals(case.at(0f, taken).playback, case.at(0f, taken, case.stand.wordsMost).playback, case.said) }
        assertFalse(case.stand.buttonsFollowWords(lyrics = true) || case.stand.buttonsFollowWords(lyrics = false), case.said)
    }

    @Test fun aSongWithoutLyricsStandsInTheMiddleOfAHighColumn() = cases(roomy, listOf(NowPlayingLook.VINYL)).filter { it.plan.place == PrimaryPlace.StackBeside }.forEach { case ->
        val at = case.at(rest = 0f, taken = 0f)
        val block = case.layout.blockHeight(case.plan.place, case.short, playbackHeight(case.plan, case.layout.columnIn(case.plan.place)), qualityBelow = false)
        val over = at.buttons - case.layout.edges.top
        val under = case.layout.height - case.layout.withoutLyricsCard.edges.bottom - at.buttons - block
        assertEquals(over.value, under.value, 21f, case.said)
    }

    @Test fun withoutTheButtonsTheTextStandsClearOfTheGrownArm() = cases(every, listOf(NowPlayingLook.VINYL)).filter { it.layout.vinylAbove }.forEach { case ->
        val arm = case.deck!!.turntable(1f, Density(1f)).arm
        assertTrue(case.at(rest = 1f, words = case.stand.wordsMost).words.value >= arm.bottom, case.said)
    }

    @Test fun withoutTheButtonsTheLyricsTakeTheirRoom() = cases(roomy).forEach { case ->
        assertTrue(case.card(1f).top <= case.card(0f).top - 60.dp, case.said)
    }

    @Test fun besideTheTextTheTurntableAndTheColumnKeepTheirPlace() = cases(roomy).forEach { case ->
        case.deck?.let { assertEquals(it.shown, it.grown, case.said) }
        val (shown, hidden) = listOf(0f, 1f).map { case.card(it) }
        assertEquals(shown.left to shown.right, hidden.left to hidden.right, case.said)
        assertEquals(case.layout.columnStart, shown.left + blurRoom, "the lines start under the title")
    }
}
