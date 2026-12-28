/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (drawVinyl with sheenBrush,
 * grooveBands and fineGrooves: the record's grooves, the light on them, the gaps between tracks, the run-out and the
 * lip) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt (the size of the label against the
 * record), licensed under the GNU General Public License, version 3. Changed for CasaAmp: baked into the turntable's
 * image, with the light turned to where the tonearm leaves the record free.
 */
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

private const val SPIN_EASE_MILLIS = 600
private const val SECONDS_PER_TURN = 5f
private const val NANOS_PER_SECOND = 1_000_000_000f

/* As fractions of the record's radius. */
internal const val LABEL_RADIUS = 0.526f
private const val RUN_OUT = LABEL_RADIUS + 0.055f
private const val LIP = 0.972f
private val trackGaps = floatArrayOf(0.665f, 0.745f, 0.83f, 0.905f)

private const val SHEEN_STOPS = 180
private const val SHEEN_TURN = 0.11f

private val vinyl = Color(0xFF09090A)

/* The label under the same light as the record: at full strength a white cover glares out of it. */
private const val LABEL_ALPHA = 0.9f

internal fun advanceRecordAngle(angle: Float, elapsedNanos: Long, speed: Float): Float =
    (angle + elapsedNanos / NANOS_PER_SECOND / SECONDS_PER_TURN * 360f * speed) % 360f

/* What turns with the record, square: the artwork as its label and the lettering around it. The vinyl looks the same
   at every angle and its light stays still, so it is drawn with the turntable and a frame only turns this layer. */
@Composable
internal fun VinylRecord(artUrl: String?, names: List<String>, spinning: Boolean, modifier: Modifier = Modifier) {
    val angle = rememberRecordAngle(spinning)
    val plainLabel = CasaTheme.colors.fill
    Box(modifier = modifier.graphicsLayer { rotationZ = angle.floatValue }, contentAlignment = Alignment.Center) {
        RecordLettering(names, Modifier.fillMaxSize())
        val label = Modifier.fillMaxSize(LABEL_RADIUS).clip(CircleShape).drawBehind { drawPlainLabel(plainLabel) }
        if (artUrl != null) HeldArtwork(artUrl, label, alpha = LABEL_ALPHA) else Box(modifier = label)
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

private fun DrawScope.drawPlainLabel(plainLabel: Color) {
    val radius = size.minDimension / 2
    val hairline = 1.dp.toPx()
    drawCircle(plainLabel, radius)
    drawCircle(Color.White.copy(alpha = 0.08f), radius - hairline / 2, style = Stroke(hairline))
    drawCircle(Color.Black.copy(alpha = 0.25f), radius * 0.6f, style = Stroke(hairline))
}

/* White that is strongest where the light is square across the grooves, on two opposite sides. */
private fun sheen(centre: Offset, peak: Float, power: Float, floor: Float = 0f): Brush {
    val stops = Array(SHEEN_STOPS + 1) { i ->
        val turn = i / SHEEN_STOPS.toFloat()
        val strength = abs(cos((turn + SHEEN_TURN) * 2 * PI.toFloat())).pow(power)
        turn to Color.White.copy(alpha = floor + (peak - floor) * strength)
    }
    return Brush.sweepGradient(*stops, center = centre)
}

/* The bands the music leaves in a record: louder passages are cut wider and take the light differently. */
private fun grooveBands(centre: Offset, radius: Float, bandWidth: Float): Brush {
    val bands = ((LIP - RUN_OUT) * radius / bandWidth).toInt().coerceIn(12, 200)
    val stops = (0..bands).map { i ->
        val fine = grain(i)
        val slow = 0.5f + 0.5f * sin(i * 0.23f + 1.7f * sin(i * 0.043f))
        (RUN_OUT + (LIP - RUN_OUT) * i / bands) to Color.Black.copy(alpha = (0.04f + 0.18f * fine * fine + 0.14f * slow).coerceAtMost(0.4f))
    }
    return Brush.radialGradient(*stops.toTypedArray(), center = centre, radius = radius)
}

private fun fineGrooves(centre: Offset, period: Float): Brush = Brush.radialGradient(
    0f to Color.Transparent,
    0.5f to Color.Black.copy(alpha = 0.14f),
    1f to Color.Transparent,
    center = centre,
    radius = period,
    tileMode = TileMode.Repeated,
)

internal fun DrawScope.drawVinyl(centre: Offset, radius: Float) {
    drawCircle(vinyl, radius, centre)

    val grooves = (RUN_OUT + LIP) / 2 * radius
    val band = Stroke((LIP - RUN_OUT) * radius)
    drawCircle(sheen(centre, peak = 0.24f, power = 5f, floor = 0.02f), grooves, centre, style = band)
    drawCircle(grooveBands(centre, radius, bandWidth = 2.4.dp.toPx()), grooves, centre, style = band)
    drawCircle(fineGrooves(centre, max(3f, 1.2.dp.toPx())), grooves, centre, style = band)

    val gap = max(1.5f, radius * 0.0045f)
    trackGaps.forEach { at ->
        drawCircle(Color.Black.copy(alpha = 0.42f), at * radius, centre, style = Stroke(gap))
        drawCircle(sheen(centre, peak = 0.16f, power = 140f), at * radius, centre, style = Stroke(gap * 0.55f))
    }

    drawCircle(sheen(centre, peak = 0.06f, power = 90f), (LABEL_RADIUS + RUN_OUT) / 2 * radius, centre, style = Stroke((RUN_OUT - LABEL_RADIUS) * radius))
    /* The label's own edge: without it a black cover cannot be told from the vinyl. */
    drawCircle(Color.White.copy(alpha = 0.16f), LABEL_RADIUS * radius + 1f, centre, style = Stroke(max(2f, radius * 0.004f)))
    drawCircle(Color.Black.copy(alpha = 0.45f), RUN_OUT * radius, centre, style = Stroke(max(1f, radius * 0.003f)))

    drawCircle(sheen(centre, peak = 0.07f, power = 5f), (LIP + 1f) / 2 * radius, centre, style = Stroke((1f - LIP) * radius))
    drawCircle(sheen(centre, peak = 0.32f, power = 12f, floor = 0.04f), radius * 0.991f, centre, style = Stroke(max(1f, radius * 0.0035f)))
    drawCircle(Color.Black.copy(alpha = 0.5f), radius - 0.75f, centre, style = Stroke(1.5f))
}
