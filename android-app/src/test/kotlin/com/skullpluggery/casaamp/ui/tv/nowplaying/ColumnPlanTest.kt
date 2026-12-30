package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Folds
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.LinkRoom
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.TitleGap
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ColumnPlanTest {
    private val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
    private val radio = listOf(PlayerAction.PLAY_PAUSE)
    private val spoken = PlayerAction.entries
    private val scales = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)

    private val phone = touched(411.dp, 914.dp)
    private val sideways = touched(914.dp, 411.dp)
    private val unfolded = touched(701.dp, 841.dp)
    private val unfoldedSideways = touched(841.dp, 701.dp)
    private val book = unfoldedSideways.copy(hinge = Hinge(upright = true, start = 411.dp, end = 411.dp))
    private val laptop = unfolded.copy(hinge = Hinge(upright = false, start = 411.dp, end = 411.dp))
    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)
    private val known = listOf(phone, touched(360.dp, 640.dp), touched(320.dp, 640.dp), sideways, touched(640.dp, 360.dp), unfolded, unfoldedSideways, book, laptop, touched(1280.dp, 800.dp), touched(800.dp, 1280.dp), television) + Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra
    private val split = listOf(220.dp, 300.dp, 411.dp, 600.dp, 841.dp, 1280.dp).flatMap { width ->
        listOf(220.dp, 260.dp, 300.dp, 345.dp, 400.dp, 500.dp, 640.dp, 800.dp).map { WindowLayout(width, it, television = false, insets = Edges(top = 24.dp)) }
    }

    /* Small phones, and the cover screens of foldables: the lowest is as wide as a large phone and little over 650 dp high. */
    private val shortPhones = listOf(320 to 568, 344 to 800, 360 to 640, 360 to 780, 360 to 840, 411 to 891, 416 to 657)
        .flatMap { (width, height) -> listOf(1f, 1.3f).map { touched(width.dp, height.dp).at(it) } }

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    private fun WindowLayout.at(scale: Float) = copy(fontScale = scale, textScale = SystemText(scale))

    private fun WindowLayout.withCard() = if (holdsLyricsCard) withLyricsCard() else this

    private val every = (known + split).flatMap { window -> scales.map { window.at(it) } }

    private fun heightUnderTheWords(plan: ColumnPlan, layout: WindowLayout): Dp =
        plan.gap + ProgressBarHeight + layout.timesHeight + if (plan.place == PrimaryPlace.Row) plan.gap + plan.transport else 0.dp

    @Test fun playAndItsNeighborsStandWholeInEveryWindowAtEverySizeOfTheFont() {
        every.flatMap { listOf(it, it.withCard()) }.forEach { layout ->
            NowPlayingLook.entries.forEach { look ->
                listOf(music, radio, spoken).forEach { actions ->
                    val plan = columnPlan(look, actions, layout)
                    val said = "$plan $look ${actions.size} in $layout"
                    assertTrue(plan.transport >= TouchTarget, said)
                    val words = layout.heightOf(plan.words)
                    when (plan.place) {
                        PrimaryPlace.Row -> assertTrue(words + heightUnderTheWords(plan, layout) <= layout.columnRoom + (if (look == NowPlayingLook.VINYL) layout.turntableLeaves else 0.dp) + 1.dp, said)
                        PrimaryPlace.Stack -> assertTrue(layout.vinylHeight + stackGap * 2 + stackHeight(MOST_PILLS) <= layout.edges.top + layout.roomAboveTitle + 1.dp, said)
                        PrimaryPlace.StackBeside -> {
                            val quality = if (plan.qualityBelow) plan.gap + layout.qualityHeight else 0.dp
                            assertTrue(maxOf(words - quality, stackHeight(MOST_PILLS)) + quality + heightUnderTheWords(plan, layout) <= layout.columnRoom + layout.turntableLeaves + 1.dp, said)
                        }
                    }
                }
            }
        }
    }

    @Test fun aPhoneHeldSidewaysKeepsItsNamesItsQualityAndTheLyricsAtEverySizeOfTheFont() {
        listOf(sideways, touched(640.dp, 360.dp)).flatMap { window -> scales.map { window.at(it) } }.forEach { layout ->
            assertTrue(layout.holdsLyricsCard, "$layout")
            val plan = columnPlan(NowPlayingLook.COVER, music, layout.withLyricsCard())
            assertTrue(plan.words.quality && plan.words.names, "$plan $layout")
        }
        assertEquals(ColumnWords.Short, columnPlan(NowPlayingLook.COVER, music, sideways.at(1f).withLyricsCard()).words)
    }

    @Test fun theKnownDevicesKeepTheirQualityEverywhere() {
        known.flatMap { window -> scales.map { window.at(it) } }.flatMap { listOf(it, it.withCard()) }.forEach { layout ->
            NowPlayingLook.entries.forEach { look -> assertTrue(columnPlan(look, music, layout).words.quality, "$look $layout") }
        }
    }

    @Test fun theLyricsCardGoesBeforeTheQualityAndTheNames() {
        every.filter { it.holdsLyricsCard }.forEach { layout ->
            val words = columnPlan(NowPlayingLook.COVER, music, layout.withLyricsCard()).words
            assertTrue(words.quality && words.names, "$layout")
        }
        assertFalse(touched(823.dp, 260.dp).holdsLyricsCard)
    }

    @Test fun theArtistAndTheAlbumShareALineOnlyWhereBothFitThereWhole() {
        assertFalse(namesInRows(listOf(100, 80), separator = 20, room = 200, free = 2))
        assertTrue(namesInRows(listOf(100, 81), separator = 20, room = 200, free = 2))
        assertFalse(namesInRows(listOf(100, 81), separator = 20, room = 200, free = 1), "no row is left for the second")
        assertFalse(namesInRows(listOf(300), separator = 20, room = 200, free = 3), "one name has its row anyway")
    }

    @Test fun aSmallPhoneKeepsThreeRowsUnderAnyTitle() = shortPhones.forEach { layout ->
        NowPlayingLook.entries.forEach { look ->
            val plan = columnPlan(look, music, layout.withCard())
            assertTrue(plan.words.quality && plan.words.names, "$plan $look $layout")
            assertEquals(ColumnWords.Full, plan.words, "$look $layout")
            assertEquals(2, layout.nameRows, "$layout")
        }
        val rows = (layout.lineOf(CasaType.rowTitle) + LinkRoom) * 2 + TitleGap
        ColumnWords.Full.title.forEach { assertTrue(layout.lineOf(it.style) * it.lines + rows + layout.qualityHeight <= layout.wordsInFull + 0.5.dp, "$layout") }
    }

    @Test fun onASmallPhoneTheLyricsCardGoesBeforeTheArtwork() {
        assertFalse(touched(320.dp, 568.dp).at(1f).holdsLyricsCard)
        shortPhones.filter { it.artShown }.forEach { assertTrue(it.withCard().artShown, "$it") }
    }

    @Test fun theWordsInFullHoldALongTitleTheNamesAndTheQuality() {
        every.forEach { layout ->
            val titles = ColumnWords.Full.title.map { layout.lineOf(it.style) * it.lines }
            titles.forEach { assertTrue(it + layout.namesLine + layout.qualityHeight <= layout.heightOf(ColumnWords.Full) + 0.5.dp, "$layout") }
        }
    }

    @Test fun lessRoomNeverBringsMoreWords() {
        scales.forEach { scale ->
            val words = (220..700 step 5).map { columnPlan(NowPlayingLook.COVER, music, touched(1400.dp, it.dp).at(scale)).words }
            assertEquals(words.sortedDescending(), words, "$scale")
        }
    }

    @Test fun theArtworkShrinksBeforeTheWordsDo() {
        scales.map { touched(411.dp, 800.dp).at(it).withCard() }.forEach { layout ->
            assertTrue(layout.artShown, "$layout")
            assertEquals(ColumnWords.Full, columnPlan(NowPlayingLook.COVER, music, layout).words, "$layout")
        }
    }

    @Test fun aStationsLineKeepsAGapInTheRoomOfTheBarItHasNot() {
        every.flatMap { listOf(it, it.withCard()) }.forEach { layout ->
            NowPlayingLook.entries.forEach { look ->
                val timed = columnPlan(look, radio, layout)
                val live = columnPlan(look, radio, layout, timed = false)
                assertEquals(timed.copy(times = live.times), live, "$look $layout")
                assertTrue(live.times.gap in 8.dp..ProgressBarHeight, "$look $layout")
                assertEquals(0.dp, timed.times.gap)
            }
        }
    }

    @Test fun aStationsLineStandsOverTheSpeakerWhereThatIsUnderIt() {
        every.forEach { layout ->
            assertEquals(layout.speakerBelowTimes, columnPlan(NowPlayingLook.COVER, radio, layout, timed = false).times.centred, "$layout")
            assertFalse(columnPlan(NowPlayingLook.COVER, radio, layout).times.centred)
        }
        assertTrue(book.at(2f).speakerBelowTimes)
    }

    @Test fun besidePillsTheQualityTakesTheColumnsWidthWhereTheWordsAreNarrow() {
        assertTrue(columnPlan(NowPlayingLook.VINYL, music, unfoldedSideways).qualityBelow)
        assertTrue(columnPlan(NowPlayingLook.VINYL, music, book).qualityBelow)
        listOf(touched(384.dp, 740.dp), touched(360.dp, 740.dp)).map { it.at(1f) }.flatMap { listOf(it, it.withLyricsCard()) }.forEach {
            assertTrue(columnPlan(NowPlayingLook.VINYL, music, it).qualityBelow, "$it")
        }
        assertFalse(columnPlan(NowPlayingLook.VINYL, music, unfolded).qualityBelow)
        assertFalse(columnPlan(NowPlayingLook.COVER, music, book).qualityBelow)
    }

    @Test fun aTelevisionShowsTheWholeColumnInBothLooks() {
        listOf(0.85f, 1f, 1.15f, 1.3f).map { television.at(it).withCard() }.forEach { layout ->
            assertTrue(layout.lyricsCard > 0.dp, "$layout")
            assertEquals(PrimaryPlace.Row to ColumnWords.Full, columnPlan(NowPlayingLook.COVER, music, layout).run { place to words }, "$layout")
            assertEquals(PrimaryPlace.StackBeside to ColumnWords.Full, columnPlan(NowPlayingLook.VINYL, music, layout).run { place to words }, "$layout")
            assertEquals(PrimaryPlace.Row, columnPlan(NowPlayingLook.VINYL, spoken, layout).place, "$layout")
        }
    }
}
