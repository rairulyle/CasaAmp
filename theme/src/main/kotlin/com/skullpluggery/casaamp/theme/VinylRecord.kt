package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val SPIN_EASE_MILLIS = 600
private const val SECONDS_PER_TURN = 5f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val GROOVES = 72
private const val GROOVE_SEED = 33

/* Light caught by the grooves: two opposed wedges, fixed while the record turns under them, each with a
   bright streak along its middle. Positions are fractions of a turn from three o'clock. */
private val sheenStops = listOf(0.125f, 0.625f).flatMap { middle ->
    listOf(
        middle - 0.075f to Color.Transparent,
        middle - 0.03f to Color.White.copy(alpha = 0.16f),
        middle - 0.006f to Color.White.copy(alpha = 0.34f),
        middle to Color.White.copy(alpha = 0.42f),
        middle + 0.006f to Color.White.copy(alpha = 0.34f),
        middle + 0.03f to Color.White.copy(alpha = 0.16f),
        middle + 0.075f to Color.Transparent,
    )
}.toTypedArray()
private val trackGaps = floatArrayOf(0.42f, 0.61f, 0.79f)

private val vinyl = Color(0xFF111114)
private val plainLabel = Color(0xFF2B2B32)

internal fun advanceRecordAngle(angle: Float, elapsedNanos: Long, speed: Float): Float =
    (angle + elapsedNanos / NANOS_PER_SECOND / SECONDS_PER_TURN * 360f * speed) % 360f

/* The record, square: the artwork turns under grooves and light that stay still, so only the artwork's layer moves. */
@Composable
internal fun VinylRecord(artUrl: String?, spinning: Boolean, modifier: Modifier = Modifier) {
    val angle = rememberRecordAngle(spinning)
    Box(modifier = modifier.drawBehind { drawRecordBase() }) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                rotationZ = angle.floatValue
                clip = true
                shape = CircleShape
            },
        ) {
            if (artUrl != null) HeldArtwork(artUrl, Modifier.fillMaxSize()) else Box(modifier = Modifier.fillMaxSize().drawBehind { drawPlainLabel() })
        }
        Box(
            modifier = Modifier.fillMaxSize().baked(key = Unit) {
                val rimShade = Brush.radialGradient(
                    0.86f to Color.Transparent,
                    0.965f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Black.copy(alpha = 0.7f),
                )
                drawRecordSurface(grooveRadii(), rimShade, Brush.sweepGradient(*sheenStops))
            },
        )
    }
}

/* The angle lives in a state read only by the record's layer, and the speed is read only in the effect, so turning
   and easing redraw one layer and recompose nothing. Pausing eases the speed to zero and keeps the angle. */
@Composable
private fun rememberRecordAngle(spinning: Boolean): FloatState {
    val angle = remember { mutableFloatStateOf(0f) }
    val speed = remember { Animatable(if (spinning) 1f else 0f) }
    LaunchedEffect(spinning) {
        if (!spinning && speed.value == 0f) return@LaunchedEffect
        launch { speed.animateTo(if (spinning) 1f else 0f, tween(SPIN_EASE_MILLIS)) }
        var last = withFrameNanos { it }
        while (spinning || speed.isRunning || speed.value > 0f) {
            withFrameNanos { now ->
                angle.floatValue = advanceRecordAngle(angle.floatValue, now - last, speed.value)
                last = now
            }
        }
    }
    return angle
}

private fun grooveRadii(): FloatArray {
    val random = Random(GROOVE_SEED)
    return FloatArray(GROOVES) { 0.2f + 0.74f * (it + random.nextFloat() * 0.8f) / GROOVES }
}

private fun DrawScope.drawRecordBase() {
    val radius = size.minDimension / 2
    drawCircle(
        brush = Brush.radialGradient(
            0.82f to Color.Black.copy(alpha = 0.55f),
            1f to Color.Transparent,
            center = center + Offset(0f, radius * 0.05f),
            radius = radius * 1.05f,
        ),
        radius = radius * 1.05f,
        center = center + Offset(0f, radius * 0.05f),
    )
    drawCircle(vinyl, radius)
}

private fun DrawScope.drawPlainLabel() {
    val radius = size.minDimension / 2
    drawCircle(plainLabel, radius * 0.34f)
    drawCircle(Color.White.copy(alpha = 0.08f), radius * 0.34f, style = Stroke(1.dp.toPx()))
    drawCircle(Color.Black.copy(alpha = 0.25f), radius * 0.2f, style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawRecordSurface(grooves: FloatArray, rimShade: Brush, sheen: Brush) {
    val radius = size.minDimension / 2
    val hairline = 1.dp.toPx() / 2
    grooves.forEachIndexed { i, fraction ->
        val color = if (i % 3 == 0) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.2f)
        drawCircle(color, radius * fraction, style = Stroke(hairline))
    }
    trackGaps.forEach { gap ->
        drawCircle(Color.Black.copy(alpha = 0.5f), radius * gap, style = Stroke(hairline * 4))
        drawCircle(Color.White.copy(alpha = 0.14f), radius * gap + hairline * 3, style = Stroke(hairline))
    }
    drawCircle(rimShade, radius)
    drawCircle(sheen, radius)
    val rim = radius * 0.035f
    drawCircle(vinyl, radius - rim / 2, style = Stroke(rim))
    drawCircle(Color.White.copy(alpha = 0.12f), radius - hairline, style = Stroke(hairline * 2))
    drawCircle(Color.Black.copy(alpha = 0.3f), radius * 0.06f, style = Stroke(hairline * 2))
}
