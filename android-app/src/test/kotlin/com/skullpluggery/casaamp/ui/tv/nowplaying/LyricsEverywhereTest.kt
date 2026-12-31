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

class LyricsEverywhereTest {
    private val music = listOf(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.NEXT)
    private val tablet = touched(1280.dp, 800.dp)
    private val tabletUpright = touched(800.dp, 1280.dp)
    private val openFolds = listOf(Folds.ultraUpright, Folds.ultraUprightSmaller, Folds.upright, touched(701.dp, 841.dp), touched(851.dp, 883.dp))
    private val phones = listOf(320 to 568, 344 to 800, 360 to 640, 360 to 780, 411 to 731, 411 to 914).map { (width, height) -> touched(width.dp, height.dp) } + Folds.ultraCover + Folds.cover
    private val ultraCoverSideways = WindowLayout(840.dp, 360.dp, television = false, insets = Edges(start = 45.dp, top = 24.dp, bottom = 24.dp))
    private val sideways = listOf(touched(914.dp, 411.dp), touched(640.dp, 360.dp), Folds.coverSideways, ultraCoverSideways)
    private val beside = listOf(WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets), tablet, Folds.ultraWide, Folds.wide) + openFolds
    private val every = (phones + tabletUpright + sideways + beside + Folds.fold8 + Folds.fold8AtOtherSizes + Folds.ultra)

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    private fun WindowLayout.at(scale: Float) = copy(fontScale = scale, textScale = SystemText(scale))

    private fun stand(window: WindowLayout, look: NowPlayingLook): ColumnStand {
        val layout = window.keepingCardRoom(look, canHaveLyrics = true, lyricsOn = true)
        val plan = columnPlan(look, music, layout)
        return ColumnStand(layout, plan, look, layout.vinylDeck.takeIf { look == NowPlayingLook.VINYL && layout.vinylShown })
    }

    @Test fun everyWindowOfADeviceHasRoomForTheLyrics() = every.flatMap { listOf(it.at(1f), it.at(1.3f)) }.forEach { window ->
        NowPlayingLook.entries.forEach { look -> assertTrue(window.holdsLyricsCard(look), "$look $window") }
    }

    @Test fun onlyBesideTheArtworkWithRoomToSpareTheyFillIt() = NowPlayingLook.entries.forEach { look ->
        beside.forEach { assertTrue(stand(it, look).lyricsFill, "$look $it") }
        (phones + tabletUpright + sideways).forEach { assertFalse(stand(it, look).lyricsFill, "$look $it") }
    }

    @Test fun anOpenFoldHeldUprightHasTheLyricsFlowBesideTheArtwork() = openFolds.flatMap { listOf(it.at(1f), it.at(1.3f)) }.forEach { window ->
        assertFalse(window.artAbove, "$window")
        NowPlayingLook.entries.map { stand(window, it) }.forEach { stand ->
            assertTrue(stand.lyricsFill, "$window")
            assertTrue(stand.card(rest = 0f, taken = 1f, stand.wordsMost).run { bottom - top } >= window.height * 0.3f, "$window")
        }
    }

    @Test fun aLowWindowOnItsSideKeepsTheCardWithTheButtonsAndWithout() = sideways.forEach { window ->
        NowPlayingLook.entries.map { stand(window, it) }.forEach { stand ->
            listOf(0f, 1f).map { stand.card(it, taken = 1f, stand.wordsMost) }.forEach { card ->
                assertTrue(card.top == window.height - window.insets.bottom - lyricsCardRoom && card.bottom == window.height, "$card in $window")
            }
        }
    }

    @Test fun forTheCardTheArtworkGetsSmallerAndDoesNotGo() = every.forEach { window ->
        val card = window.withLyricsCard()
        assertTrue(!window.artShown || card.artShown, "$window")
        if (window.vinylAbove) assertTrue(card.vinylAbove && card.vinylColumn.turntable <= window.vinylColumn.turntable, "$window")
    }

    @Test fun overTheCardATabletHeldUprightKeepsAllOfItsWordsAndALargeRecord() {
        val window = tabletUpright
        val layout = window.withLyricsCard()
        assertTrue(layout.vinylColumn.run { words == ColumnWords.Full && speaker }, "$window")
        assertTrue(layout.vinylPlace.turntable(Density(1f)).record.height > window.height.value * 0.5f, "$window")
    }

    @Test fun theCardGoesOnlyInAWindowTooLowForTheNamesAndTheQualityOverIt() = NowPlayingLook.entries.forEach { look ->
        listOf(360.dp, 411.dp, 752.dp, 1280.dp).forEach { width ->
            val without = (200..1_000).filter { !touched(width, it.dp).copy(deck = look == NowPlayingLook.VINYL).holdsLyricsCard(look) }
            assertEquals(200..333, without.first()..without.last(), "$look $width")
            assertEquals(without.last() - without.first() + 1, without.size, "$look $width: once there, it stays")
        }
    }
}
