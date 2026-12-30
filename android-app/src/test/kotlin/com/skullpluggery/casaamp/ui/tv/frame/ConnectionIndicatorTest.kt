package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SystemText
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.library.tabsHeight
import com.skullpluggery.casaamp.ui.tv.nowplaying.PrimaryPlace
import com.skullpluggery.casaamp.ui.tv.nowplaying.ProgressBarHeight
import com.skullpluggery.casaamp.ui.tv.nowplaying.columnPlan
import com.skullpluggery.casaamp.ui.tv.nowplaying.handleBottom
import com.skullpluggery.casaamp.ui.tv.nowplaying.heightOf
import com.skullpluggery.casaamp.ui.tv.nowplaying.holdsLyricsCard
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsBeside
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsControlsWidth
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsHeaderBottom
import com.skullpluggery.casaamp.ui.tv.nowplaying.stackGap
import com.skullpluggery.casaamp.ui.tv.nowplaying.stackHeight
import com.skullpluggery.casaamp.ui.tv.nowplaying.withLyricsCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* Both bars, the one across the top and the corner over a bar at the bottom, show the speaker with `speakerFace`. */
class ConnectionIndicatorTest {
    private val room = Player(playerId = "living", name = "Living Room")
    private val television = WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)
    private val phone = WindowLayout(360.dp, 840.dp, television = false, insets = Edges(top = 40.dp, bottom = 24.dp))
    private val layouts = listOf(
        television,
        phone,
        WindowLayout(840.dp, 360.dp, television = false, insets = Edges(start = 40.dp, top = 24.dp)),
        WindowLayout(1280.dp, 800.dp, television = false, insets = Edges(top = 24.dp)),
        WindowLayout(673.dp, 841.dp, television = false, insets = Edges(top = 32.dp)),
        WindowLayout(1280.dp, 800.dp, television = false),
    ).flatMap { layout -> listOf(1f, 1.3f, 2f).map { layout.copy(fontScale = it, textScale = SystemText(it)) } }

    /* A television's text grows to 1.3 at most. */
    private val shown = layouts.filter { !it.television || it.fontScale <= 1.3f }

    private val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)

    private fun barBottom(layout: WindowLayout): Dp = layout.edges.top + barHeight(layout)

    private fun bottomBar(layout: WindowLayout): Dp = barsRoom(layout, hasPlayer = true)

    /* Search's field is no higher than the tabs, and stands in their place. */
    private fun tabsBottom(layout: WindowLayout): Dp = barBottom(layout) + BarGap + ScrollRoom + tabsHeight + if (layout.chipsBelowTabs) tabsHeight + CasaSpace.small else 0.dp

    /* What a pill of any width lies in. */
    private fun pill(layout: WindowLayout, over: PillOver, panelOpen: Boolean = false): DpRect {
        val place = pillPlace(layout, over, bottomBar(layout), panelOpen)
        val top = if (place.atTop) place.away else layout.height - place.away - pillHeight(layout)
        return DpRect(place.start, top, layout.width - place.end, top + pillHeight(layout))
    }

    private fun inMargin(layout: WindowLayout) = pillHeight(layout) <= layout.edges.top - layout.insets.top

    /* The top of the highest thing over the bar: the title, or the pills beside or over it. */
    private fun controlsTop(look: NowPlayingLook, layout: WindowLayout): Dp {
        val plan = columnPlan(look, music, layout)
        val underWords = plan.gap + ProgressBarHeight + layout.timesHeight + if (plan.place == PrimaryPlace.Row) plan.gap + plan.transport else 0.dp
        val words = layout.heightOf(plan.words)
        val high = when (plan.place) {
            PrimaryPlace.Row -> words
            PrimaryPlace.Stack -> words + stackGap + stackHeight(music.size + 1)
            PrimaryPlace.StackBeside -> maxOf(words, stackHeight(music.size + 1) + if (plan.qualityBelow) plan.gap + layout.qualityHeight else 0.dp)
        }
        return layout.height - layout.edges.bottom - underWords - high
    }

    @Test fun whileTheNoticeShowsTheSpeakerControlSaysNothingOfItsOwn() =
        ConnectionNotice.entries.forEach { notice ->
            listOf(room, null).forEach { speaker ->
                listOf(null, R.string.mini_no_speakers).forEach { reason ->
                    assertEquals(SpeakerFace.Awaited, speakerFace(notice, speaker, reason), "$notice $speaker $reason")
                }
            }
        }

    @Test fun withoutANoticeTheSpeakerShowsAsSoonAsItIsKnown() {
        assertEquals(SpeakerFace.Awaited, speakerFace(notice = null, speaker = null, noSpeaker = null))
        assertEquals(SpeakerFace.Chosen(room), speakerFace(notice = null, speaker = room, noSpeaker = null))
        assertEquals(SpeakerFace.Missing(R.string.mini_no_speakers), speakerFace(notice = null, speaker = null, noSpeaker = R.string.mini_no_speakers))
    }

    @Test fun everyNoticeHasItsOwnWords() {
        assertEquals(R.string.speakers_connecting, wordsOf(ConnectionNotice.CONNECTING))
        assertEquals(R.string.frame_reconnecting, wordsOf(ConnectionNotice.RECONNECTING))
        assertEquals(R.string.error_client_certificate, wordsOf(ConnectionNotice.CERTIFICATE_WANTED))
        assertEquals(R.string.local_network_wanted, wordsOf(ConnectionNotice.LOCAL_NETWORK_WANTED))
    }

    @Test fun onAPageThePillCoversNoBarNoTabsNoFieldAndNoCompactPlayer() = layouts.forEach { layout ->
        val pill = pill(layout, PillOver.PAGE)
        assertTrue(pill.top >= layout.insets.top, "$pill in $layout")
        if (inMargin(layout)) return@forEach assertTrue(pill.bottom <= layout.edges.top, "$pill in $layout")
        assertTrue(pill.top >= tabsBottom(layout), "$pill in $layout")
        assertTrue(pill.bottom <= layout.height - maxOf(bottomBar(layout), layout.edges.bottom), "$pill in $layout")
    }

    /* The parts of the bars where each arrangement has them, in the window. */
    private fun bars(layout: WindowLayout): List<DpRect> {
        val (left, right) = layout.edges.start to layout.width - layout.edges.end
        val floor = layout.height - layout.edges.bottom
        val player = miniPlayerFit(layout).height
        return when (layout.bars) {
            BarArrangement.TWO_AT_BOTTOM -> listOf(
                DpRect(left, floor - BarHeight, right, floor),
                DpRect(left, floor - BarHeight - CasaSpace.small - player, right, floor - BarHeight - CasaSpace.small),
            )
            BarArrangement.ONE_AT_BOTTOM -> listOf(DpRect(left, floor - barHeight(layout), right, floor))
            BarArrangement.ONE_AT_TOP -> listOf(DpRect(left, layout.edges.top, right, layout.edges.top + barHeight(layout)))
        }
    }

    @Test fun inEveryArrangementThePillIsClearOfTheBarsAndNearTheEdgeTheyLeaveFree() {
        assertEquals(BarArrangement.entries.toSet(), layouts.map { it.bars }.toSet())
        layouts.forEach { layout ->
            val pill = pill(layout, PillOver.PAGE)
            bars(layout).forEach { bar -> assertTrue(pill.bottom <= bar.top || pill.top >= bar.bottom, "$pill on $bar in $layout") }
            if (layout.sectionsBelow && !inMargin(layout)) assertEquals(BarGap.value, (bars(layout).minOf { it.top } - pill.bottom).value, 0.01f, "$pill in $layout")
        }
    }

    /* Without music there is no compact player, and no place kept for one. */
    @Test fun withoutMusicThePillComesDownToTheDestinations() = layouts.filter { it.sectionsBelow && !inMargin(it) }.forEach { layout ->
        val place = pillPlace(layout, PillOver.PAGE, barsRoom(layout, hasPlayer = false), panelOpen = false)
        assertEquals(BarHeight + BarGap + layout.edges.bottom, place.away, "$layout")
    }

    @Test fun thePillStandsOnTheBarsThatAreThere() = layouts.filter { it.sectionsBelow }.forEach { layout ->
        val bars = barsRoom(layout, hasPlayer = true)
        assertEquals(bars, pillsStandOn(layout, bars, playerThere = true), "$layout")
        assertEquals(if (layout.bars == BarArrangement.TWO_AT_BOTTOM) destinationsRoom(layout) else bars, pillsStandOn(layout, bars, playerThere = false), "$layout")
        assertEquals(0.dp, pillsStandOn(layout, 0.dp, playerThere = false), "a page without bars")
    }

    @Test fun aTelevisionsMarginHoldsThePillsAtItsLargestFont() {
        val largest = television.copy(fontScale = 1.5f, textScale = SystemText(1.5f))
        assertTrue(pillPlace(largest, PillOver.PAGE, bottomBar = 0.dp, panelOpen = false).inMargin)
        assertTrue(pill(largest, PillOver.PAGE).bottom <= largest.edges.top)
    }

    @Test fun inNowPlayingThePillStandsOnTheArtworkClearOfTheHandleTheTitleAndTheControls() = shown.forEach { window ->
        listOfNotNull(window, window.withLyricsCard().takeIf { window.holdsLyricsCard }).forEach { player ->
            NowPlayingLook.entries.forEach { look ->
                val pill = pill(window, PillOver.PLAYER)
                val case = "$look $pill in $player"
                assertTrue(pill.top >= window.handleTop + handleBottom, case)
                assertTrue(if (window.artAbove) pill.bottom <= controlsTop(look, player) else pill.right <= window.artMaxWidth + 0.5.dp, case)
            }
        }
    }

    @Test fun onTheLyricsPageThePillStandsUnderTheNamesOrBesideTheWords() = shown.forEach { layout ->
        val pill = pill(layout, PillOver.LYRICS)
        assertTrue(pill.top >= layout.handleTop + handleBottom, "$pill in $layout")
        if (layout.lyricsBeside) assertTrue(pill.right <= layout.lyricsControlsWidth, "$pill in $layout") else assertTrue(pill.top >= lyricsHeaderBottom(layout), "$pill in $layout")
    }

    @Test fun thePillKeepsBesideAPanelAndToTheBottomOfOneThatFillsTheWindow() = shown.forEach { layout ->
        PillOver.entries.filterNot { it == PillOver.PAGE && inMargin(layout) }.forEach { over ->
            val pill = pill(layout, over, panelOpen = true)
            if (layout.compact) assertEquals(layout.height - layout.edges.bottom, pill.bottom, "$over $layout") else assertTrue(pill.right <= layout.width - layout.panelWidth, "$over $pill in $layout")
            assertTrue(pill.right - pill.left >= TouchTarget * 3, "$over $pill in $layout")
        }
    }

    @Test fun thePillKeepsToOneSideOfAFold() {
        val book = WindowLayout(841.dp, 701.dp, television = false, insets = Edges(top = 24.dp), hinge = Hinge(upright = true, start = 411.dp, end = 430.dp))
        PillOver.entries.forEach { over -> assertTrue(pill(book, over).right <= 411.dp, "$over") }
    }

    @Test fun onATelevisionsPagesThePillStandsInTheMarginAboveTheBar() = shown.filter { it.television }.forEach { layout ->
        val pill = pill(layout, PillOver.PAGE)
        assertTrue(pill.top >= 0.dp && pill.bottom <= CasaSpace.edgeVertical, "$layout")
        assertEquals(pill, pill(layout, PillOver.PAGE, panelOpen = true))
    }

    /* The words beside the cover begin further right, and the title and the names under it. */
    @Test fun onATelevisionThePillLiesOnTheCoverOfTheOpenLyrics() = shown.filter { it.television }.forEach { layout ->
        val pill = pill(layout, PillOver.LYRICS)
        val controls = layout.lineOf(CasaType.rowTitle) + layout.lineOf(CasaType.body) + CasaSpace.medium + CasaSpace.small + ProgressBarHeight + layout.timesLine + layout.transportButton
        assertTrue(pill.bottom <= layout.height - layout.edges.bottom - controls, "$pill in $layout")
        assertTrue(pill.right <= layout.lyricsControlsWidth, "$pill in $layout")
    }
}
