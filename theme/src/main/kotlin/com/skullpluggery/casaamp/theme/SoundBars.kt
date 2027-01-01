package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.sin

private const val ROUND_MILLIS = 2_400
private const val SETTLE_MILLIS = 250
private const val QUIET_SIZE = 0.65f

internal class SoundBar(val x: Float, val rest: Float, private val reach: Float, private val waves: Int) {
    fun height(phase: Float, swing: Float, loudness: Float): Float {
        val wave = sin(2 * PI.toFloat() * waves * phase)
        return lerp(rest, (rest + reach * wave) * lerp(QUIET_SIZE, 1f, loudness), swing)
    }
}

/* How far each bar moves on the icons' grid, and how often in a round. Whole waves end a round where the next one starts. */
private val swings = listOf(1.5f to 3, 4.5f to -2, 5f to 2, 4.5f to -3, 1.5f to 2)

internal val soundBars: List<SoundBar> = AppIcons.Sound.parts
    .map { part ->
        val (from, to) = addPathNodes(part.data)
        from as PathNode.MoveTo
        from.x to (to as PathNode.LineTo).y - from.y
    }
    .sortedBy { (x) -> x }
    .zip(swings) { (x, rest), (reach, waves) -> SoundBar(x, rest, reach, waves) }

/* AppIcons.Sound, whose bars move while there is sound, and the more the louder it is. */
@Composable
fun rememberSoundBars(sounds: Boolean, loudness: () -> Float = { 1f }): Painter {
    val effects = LocalEffects.current
    val moves = effects.movesWhile(sounds) && !animationsAreRemoved()
    val swing = animateFloatAsState(if (moves) 1f else 0f, if (effects.motion) tween(SETTLE_MILLIS) else snap(), label = "soundBarsSwing")
    val swinging by remember(swing) { derivedStateOf { swing.value > 0f } }
    val phase = if (moves || swinging) rememberRounds() else null
    val loud by rememberUpdatedState(loudness)
    val stroke = LocalIconStroke.current
    return remember(stroke, swing, phase) { SoundBarsPainter(stroke) { bar -> bar.height(phase?.value ?: 0f, swing.value, loud()) } }
}

@Composable
private fun rememberRounds() = rememberInfiniteTransition(label = "soundBars").animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(ROUND_MILLIS, easing = LinearEasing)),
    label = "soundBarsPhase",
)

/* The system's own switch, which Compose follows for animations but not for what a microphone moves. */
@Composable
private fun animationsAreRemoved(): Boolean = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f

private class SoundBarsPainter(private val stroke: Float, private val heightOf: (SoundBar) -> Float) : Painter() {
    private var filter: ColorFilter? = null

    override val intrinsicSize = Size.Unspecified

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        filter = colorFilter
        return true
    }

    override fun DrawScope.onDraw() {
        val unit = size.minDimension / ICON_GRID
        soundBars.forEach { bar ->
            val half = heightOf(bar) / 2
            drawLine(
                color = Color.Black,
                start = Offset(bar.x, ICON_GRID / 2 - half) * unit,
                end = Offset(bar.x, ICON_GRID / 2 + half) * unit,
                strokeWidth = stroke * unit,
                cap = StrokeCap.Round,
                colorFilter = filter,
            )
        }
    }
}
