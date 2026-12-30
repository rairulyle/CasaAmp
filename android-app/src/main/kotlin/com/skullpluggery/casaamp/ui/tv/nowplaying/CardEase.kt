package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.TurntablePlace
import com.skullpluggery.casaamp.theme.lerp
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* The window with the card's room given back to the player. */
internal val WindowLayout.withoutLyricsCard: WindowLayout
    get() = if (lyricsCard == 0.dp) this else copy(insets = insets.copy(bottom = insets.bottom - lyricsCard), lyricsCard = 0.dp)

/* The card's room is kept for a song without lyrics as well: the buttons must not move from under a finger that presses Next
   again. */
internal fun WindowLayout.keepingCardRoom(look: NowPlayingLook, canHaveLyrics: Boolean, lyricsOn: Boolean): WindowLayout =
    copy(deck = look == NowPlayingLook.VINYL).run { if (canHaveLyrics && lyricsOn && holdsLyricsCard(look)) withLyricsCard() else this }

/* How much of the lyrics' card's room is taken so far, 0 to 1. The turntable is laid out for the next track at once, and only
   drawn on its way there: no size is measured, and no picture loaded, for what lies between, as `animateBounds` would. */
@Stable
internal class CardEase(private val room: () -> Float) {
    val taken: Float get() = room()
}

@Composable
internal fun rememberCardEase(): CardEase {
    val room = if (LocalWindowLayout.current.lyricsCard > 0.dp) 1f else 0f
    val eased = animateFloatAsState(room, CasaMotion.cardMakesRoom, label = "cardRoom")
    /* Without motion in the frame of the new layout itself: a `snap` would come one later. */
    val atOnce = room.takeUnless { LocalEffects.current.motion }
    return remember(eased, atOnce) { CardEase { atOnce ?: eased.value } }
}

/* On the card itself: it shows once the text has made way for it. */
internal fun Modifier.cardComesIn(taken: State<Float>): Modifier = graphicsLayer { alpha = smoothStep(taken.value * 2 - 1) }

/* Every place the turntable is drawn at in this window: with the lyrics' card and without, the buttons there and gone. */
internal class TurntableWays(private val withoutCard: Pair<TurntablePlace, TurntablePlace>, private val withCard: Pair<TurntablePlace, TurntablePlace>) {
    val all = listOf(withoutCard, withCard).flatMap { it.toList() }

    fun at(rest: Float, taken: Float): TurntablePlace =
        lerp(lerp(withoutCard.first, withoutCard.second, rest), lerp(withCard.first, withCard.second, rest), taken)
}

/* A turntable beside the text keeps its size with the card. */
internal fun WindowLayout.turntableWays(place: PrimaryPlace, density: Density): TurntableWays {
    fun WindowLayout.ways() = vinylDeck(place).run { shown.turntable(density) to grown.turntable(density) }
    if (!vinylAbove) return ways().let { TurntableWays(it, it) }
    return TurntableWays(withoutLyricsCard.ways(), withoutLyricsCard.withLyricsCard().ways())
}
