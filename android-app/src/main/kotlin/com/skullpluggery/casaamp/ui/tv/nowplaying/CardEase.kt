package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout

private const val EASE_MILLIS = 450

/* The window with the card's room given back to the player. */
internal val WindowLayout.withoutLyricsCard: WindowLayout
    get() = if (lyricsCard == 0.dp) this else copy(insets = insets.copy(bottom = insets.bottom - lyricsCard), lyricsCard = 0.dp)

/* The card's room, once a track with lyrics has taken it, stays for the tracks without them until now playing is left: the
   buttons must not move from under a finger that presses Next again. */
internal class CardRoom {
    private var taken = false

    fun kept(card: Boolean, canStand: Boolean): Boolean {
        taken = canStand && (card || taken)
        return taken
    }
}

/* How much of the lyrics' card's room is taken so far, 0 to 1. The player is laid out for the next track at once, and only
   drawn on its way there: no size is measured, and no picture loaded, for what lies between. */
@Stable
internal class CardEase(card: Boolean) {
    private val animation = Animatable(if (card) 1f else 0f)
    private var motion = true
    private var target = animation.value

    val taken: Float get() = if (motion) animation.value else target

    internal fun aim(card: Boolean, motion: Boolean) {
        target = if (card) 1f else 0f
        this.motion = motion
    }

    internal suspend fun run() {
        if (motion) animation.animateTo(target, tween(EASE_MILLIS)) else animation.snapTo(target)
    }
}

@Composable
internal fun rememberCardEase(): CardEase {
    val card = LocalWindowLayout.current.lyricsCard > 0.dp
    val motion = LocalEffects.current.motion
    val ease = remember { CardEase(card) }
    ease.aim(card, motion)
    LaunchedEffect(ease, card, motion) { ease.run() }
    return ease
}

/* On the column, which stands on the card, or on the window's end without one. */
internal fun Modifier.easedOverCard(ease: CardEase, layout: WindowLayout): Modifier = graphicsLayer {
    translationY = columnLift(ease.taken, layout.lyricsCard).toPx()
}

/* How far below its place the column is drawn. */
internal fun columnLift(taken: Float, card: Dp): Dp = card - lyricsCardTakes * taken

/* On the card itself: it shows once the text has made way for it. */
internal fun Modifier.cardComesIn(ease: CardEase): Modifier = graphicsLayer { alpha = smoothStep(ease.taken * 2 - 1) }

/* The height a turntable above the text is drawn for: it grows and shrinks from its size for the last track to the one for
   this. Null where the card does not change it. */
@Composable
internal fun easedTurntableHeight(ease: CardEase, layout: WindowLayout): (() -> Float)? {
    if (layout.hinge != null || !layout.artAbove || !layout.artShown) return null
    val plain = layout.withoutLyricsCard
    val (without, with) = with(LocalDensity.current) { listOf(plain, plain.withLyricsCard()).map { it.vinylHeight.toPx() } }
    return remember(ease, without, with) { { lerp(without, with, ease.taken) } }
}
