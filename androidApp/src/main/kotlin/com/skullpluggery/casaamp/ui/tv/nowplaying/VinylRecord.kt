package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.skullpluggery.casaamp.ui.common.effects.WithPreviewArt
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/* The record and its tonearm, in fractions of the record's diameter. The box is wider than the record
   so the arm's pivot sits beside it. */
private const val RECORD_ASPECT = 1.2f
private val pivot = Offset(1.10f, 0.13f)
private val stylus = Offset(0.84f, 0.72f)
private const val ARM_OFF_DEGREES = -22f
private const val ARM_SWING_MILLIS = 700
private const val SPIN_EASE_MILLIS = 600
private const val DEGREES_PER_SECOND = 200f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val GROOVES = 72
private const val GROOVE_SEED = 33

internal fun advanceRecordAngle(angle: Float, elapsedNanos: Long, speed: Float): Float =
    (angle + elapsedNanos / NANOS_PER_SECOND * DEGREES_PER_SECOND * speed) % 360f

@Composable
fun VinylRecord(artUrl: String?, spinning: Boolean, modifier: Modifier = Modifier) {
    val angle = rememberRecordAngle(spinning)
    val arm by animateFloatAsState(
        targetValue = if (spinning) 0f else ARM_OFF_DEGREES,
        animationSpec = tween(ARM_SWING_MILLIS, easing = FastOutSlowInEasing),
        label = "tonearm",
    )
    Box(modifier = modifier.aspectRatio(RECORD_ASPECT, matchHeightConstraintsFirst = true)) {
        val disc = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).align(Alignment.CenterStart)
        Box(modifier = disc.drawBehind { drawRecordBase() })
        Box(
            modifier = disc.graphicsLayer {
                rotationZ = angle.floatValue
                clip = true
                shape = CircleShape
            },
        ) {
            if (artUrl != null) RecordArt(artUrl) else Box(modifier = Modifier.fillMaxSize().drawBehind { drawPlainLabel() })
        }
        Box(
            modifier = disc
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithCache {
                    val grooves = grooveRadii()
                    val rimShade = Brush.radialGradient(
                        0.86f to Color.Transparent,
                        0.965f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0.7f),
                    )
                    val sheen = Brush.sweepGradient(
                        0.05f to Color.Transparent,
                        0.12f to Color.White.copy(alpha = 0.13f),
                        0.2f to Color.Transparent,
                        0.55f to Color.Transparent,
                        0.62f to Color.White.copy(alpha = 0.10f),
                        0.7f to Color.Transparent,
                    )
                    onDrawBehind { drawRecordSurface(grooves, rimShade, sheen) }
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = arm
                    transformOrigin = TransformOrigin(pivot.x / RECORD_ASPECT, pivot.y)
                }
                .drawBehind { drawTonearm() },
        )
    }
}

@Composable
private fun RecordArt(url: String) {
    val context = LocalContext.current
    AsyncImage(
        model = remember(url) { ImageRequest.Builder(context).data(url).crossfade(true).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
}

/* The angle lives in a state read only by the record's layer, so turning it redraws one layer and
   recomposes nothing. Pausing eases the speed to zero and keeps the angle for the next start. */
@Composable
private fun rememberRecordAngle(spinning: Boolean): FloatState {
    val angle = remember { mutableFloatStateOf(0f) }
    val speed by animateFloatAsState(if (spinning) 1f else 0f, tween(SPIN_EASE_MILLIS), label = "recordSpeed")
    if (spinning || speed > 0f) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    angle.floatValue = advanceRecordAngle(angle.floatValue, now - last, speed)
                    last = now
                }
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
            radius = radius * 1.12f,
        ),
        radius = radius * 1.12f,
        center = center + Offset(0f, radius * 0.05f),
    )
    drawCircle(CasaColors.vinyl, radius)
}

private fun DrawScope.drawPlainLabel() {
    val radius = size.minDimension / 2
    drawCircle(CasaColors.vinylLabel, radius * 0.34f)
    drawCircle(Color.White.copy(alpha = 0.08f), radius * 0.34f, style = Stroke(1.dp.toPx()))
    drawCircle(Color.Black.copy(alpha = 0.25f), radius * 0.2f, style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawRecordSurface(grooves: FloatArray, rimShade: Brush, sheen: Brush) {
    val radius = size.minDimension / 2
    val hairline = 1.dp.toPx() / 2
    grooves.forEachIndexed { i, fraction ->
        val color = if (i % 3 == 0) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.1f)
        drawCircle(color, radius * fraction, style = Stroke(hairline))
    }
    listOf(0.42f, 0.61f, 0.79f).forEach { gap ->
        drawCircle(Color.Black.copy(alpha = 0.32f), radius * gap, style = Stroke(hairline * 3))
        drawCircle(Color.White.copy(alpha = 0.07f), radius * gap + hairline * 3, style = Stroke(hairline))
    }
    drawCircle(rimShade, radius)
    drawCircle(sheen, radius)
    val rim = radius * 0.035f
    drawCircle(CasaColors.vinyl, radius - rim / 2, style = Stroke(rim))
    drawCircle(Color.White.copy(alpha = 0.12f), radius - hairline, style = Stroke(hairline * 2))
    drawCircle(Color.Black.copy(alpha = 0.3f), radius * 0.06f, style = Stroke(hairline * 2))
    drawCircle(Color.Black, radius * 0.022f)
    drawCircle(Color.White.copy(alpha = 0.2f), radius * 0.022f, style = Stroke(hairline * 2))
}

private fun DrawScope.drawTonearm() {
    val d = size.height
    val p = Offset(pivot.x * d, pivot.y * d)
    val s = Offset(stylus.x * d, stylus.y * d)
    val length = hypot(s.x - p.x, s.y - p.y)
    val direction = Offset((s.x - p.x) / length, (s.y - p.y) / length)
    val joint = p + direction * (length * 0.84f)
    val headAngle = atan2(direction.y, direction.x) + 0.45f
    val head = joint + Offset(cos(headAngle), sin(headAngle)) * (length * 0.2f)
    val weight = p - direction * (d * 0.11f)
    val shadow = Offset(d * 0.014f, d * 0.022f)

    drawLine(Color.Black.copy(alpha = 0.35f), p + shadow, joint + shadow, d * 0.02f, StrokeCap.Round)
    drawLine(Color.Black.copy(alpha = 0.35f), joint + shadow, head + shadow, d * 0.05f, StrokeCap.Round)
    drawLine(CasaColors.metalDark, p, weight, d * 0.065f, StrokeCap.Round)
    drawLine(CasaColors.metalShadow, weight + direction * (d * 0.02f), weight - direction * (d * 0.005f), d * 0.066f, StrokeCap.Butt)
    drawLine(CasaColors.metalShadow, p, joint, d * 0.02f, StrokeCap.Round)
    drawLine(CasaColors.metal, p, joint, d * 0.013f, StrokeCap.Round)
    drawLine(CasaColors.metalDark, joint, head, d * 0.045f, StrokeCap.Round)
    drawLine(CasaColors.metalShadow, joint, head, d * 0.012f, StrokeCap.Round)
    drawCircle(
        brush = Brush.radialGradient(listOf(CasaColors.metalShadow, CasaColors.metalDark), center = p - Offset(d * 0.015f, d * 0.015f), radius = d * 0.07f),
        radius = d * 0.06f,
        center = p,
    )
    drawCircle(Color.White.copy(alpha = 0.15f), d * 0.06f, p, style = Stroke(1.dp.toPx()))
    drawCircle(
        brush = Brush.radialGradient(listOf(CasaColors.metal, CasaColors.metalShadow), center = p - Offset(d * 0.008f, d * 0.008f), radius = d * 0.035f),
        radius = d * 0.028f,
        center = p,
    )
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylRecordArtPreview() = CasaAmpTheme {
    WithPreviewArt { VinylRecord(artUrl = "preview", spinning = true, modifier = Modifier.height(420.dp)) }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylRecordPausedPreview() = CasaAmpTheme {
    WithPreviewArt { VinylRecord(artUrl = "preview", spinning = false, modifier = Modifier.height(420.dp)) }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylRecordNoArtPreview() = CasaAmpTheme {
    VinylRecord(artUrl = null, spinning = true, modifier = Modifier.height(420.dp))
}
