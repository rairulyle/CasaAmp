package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.bareLabelIn
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.math.roundToInt

private const val EASE_MILLIS = 450

/* The window with the card's room given back to the player. */
internal val WindowLayout.withoutLyricsCard: WindowLayout
    get() = if (lyricsCard == 0.dp) this else copy(insets = insets.copy(bottom = insets.bottom - lyricsCard), lyricsCard = 0.dp)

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
internal fun Modifier.easedOverCard(ease: CardEase, layout: WindowLayout): Modifier = if (layout.columnScrolls) this else graphicsLayer {
    translationY = columnLift(ease.taken, layout.lyricsCard).toPx()
}

/* How far below its place the column is drawn. */
internal fun columnLift(taken: Float, card: Dp): Dp = card - lyricsCardTakes * taken

/* On the card itself: it shows once the text has made way for it. */
internal fun Modifier.cardComesIn(ease: CardEase): Modifier = graphicsLayer { alpha = smoothStep(ease.taken * 2 - 1) }

/* On a turntable above the text: it grows and shrinks from its size for the last track to the one for this. */
internal fun Modifier.easedTurntable(ease: CardEase, layout: WindowLayout, centred: Boolean): Modifier {
    if (layout.hinge != null || !layout.artAbove || !layout.artShown) return this
    val plain = layout.withoutLyricsCard
    val heights = listOf(plain.vinylHeight, plain.withLyricsCard().vinylHeight)
    return graphicsLayer {
        val drawn = lerp(heights[0].toPx(), heights[1].toPx(), ease.taken)
        val width = size.width.roundToInt()
        val at = bareLabelIn(IntSize(width, size.height.roundToInt()), centred)
        val from = bareLabelIn(IntSize(width, drawn.roundToInt()), centred)
        val (scale, x, y) = moved(at, from)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = scale
        scaleY = scale
        translationX = x
        translationY = y
    }
}

/* The scale about the top left corner, and then the shift, that bring what is at `at` to `to`. */
internal fun moved(at: Rect, to: Rect): Triple<Float, Float, Float> {
    val scale = if (at.width > 0f) to.width / at.width else 1f
    return Triple(scale, to.left - at.left * scale, to.top - at.top * scale)
}
