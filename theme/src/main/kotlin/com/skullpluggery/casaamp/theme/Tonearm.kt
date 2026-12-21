/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (the arm's proportions and parts,
 * drawTonearm, cylinder, box, drawArmBase and their metal finishes) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArm.kt (the stylus reach and
 * tubeDegreesFor, which turns the arm to put the stylus a given distance from the record's centre) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt (the turntable's record size, which sets
 * the arm's size against the record), licensed under the GNU General Public License, version 3. Changed for CasaAmp: laid out beside a platter on a landscape TV
 * screen, with a rest beside the platter and a cartridge under the headshell; no touch, drag or time arc; the arm
 * follows the track only in visible steps; the arm and its shadow are baked into images that only turn.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/* The arm, in fractions of the turntable's height. Its parts are measured in arm units, as in Mochy's drawing. */
internal val armPivot = Offset(0.99f, 0.335f)
private const val ARM_UNIT = 0.58f
private const val ARM_LENGTH = 0.876f
private const val HEAD_BEND = 27f
private const val STYLUS_ALONG = 0.145f
internal const val ARM_REST_DEGREES = 92f

/* Where the stylus runs, as fractions of the record's radius: the lead-in at the start of a track, the last groove at its end. */
internal const val OUTER_GROOVE = 0.92f
internal const val INNER_GROOVE = 0.24f

/* The arm follows the track in steps this big: each moves the stylus a few pixels, so it reads as movement. */
internal const val ARM_STEP_DEGREES = 0.5f
private const val ARM_CHECK_MILLIS = 1_000L
private const val ARM_SWING_MILLIS = 900
private const val ARM_SHADOW_ALPHA = 0.42f
internal val armShadowOffset = Offset(0.008f, 0.016f)

internal val armBaseBounds = Rect(
    left = armPivot.x - 0.11f * ARM_UNIT,
    top = armPivot.y - 0.105f * ARM_UNIT,
    right = armPivot.x + 0.09f * ARM_UNIT,
    bottom = armPivot.y + 0.275f * ARM_UNIT,
)
internal val armRestCentre = armPivot + unit(ARM_REST_DEGREES) * (0.62f * ARM_LENGTH * ARM_UNIT)
internal const val ARM_REST_RADIUS = 0.022f

private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
private fun deg(radians: Float) = Math.toDegrees(radians.toDouble()).toFloat()
private fun unit(degrees: Float) = Offset(cos(rad(degrees)), sin(rad(degrees)))

private val stylusReach = hypot(ARM_LENGTH + STYLUS_ALONG * cos(rad(HEAD_BEND)), STYLUS_ALONG * sin(rad(HEAD_BEND))) * ARM_UNIT
private val stylusDegrees = deg(atan2(STYLUS_ALONG * sin(rad(HEAD_BEND)), ARM_LENGTH + STYLUS_ALONG * cos(rad(HEAD_BEND))))

/* The tube's angle (0 = right, 90 = down) that puts the stylus on the groove for `progress` through the track. */
internal fun armDegreesFor(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val radius = (OUTER_GROOVE + (INNER_GROOVE - OUTER_GROOVE) * p) * RECORD_RADIUS
    val toCentre = platterCentre - armPivot
    val distance = toCentre.getDistance()
    val turn = acos(((stylusReach * stylusReach + distance * distance - radius * radius) / (2 * stylusReach * distance)).coerceIn(-1f, 1f))
    return deg(atan2(toCentre.y, toCentre.x)) - deg(turn) - stylusDegrees
}

internal fun stylusAt(degrees: Float): Offset =
    armPivot + unit(degrees) * (ARM_LENGTH * ARM_UNIT) + unit(degrees + HEAD_BEND) * (STYLUS_ALONG * ARM_UNIT)

/* The angle to show: the target once it is a visible step from what is shown, else what is shown. */
internal fun armAngleShown(shown: Float, target: Float): Float = if (abs(target - shown) >= ARM_STEP_DEGREES) target else shown

/* The parts as rectangles in arm units: along the tube from the pivot, and across it. */
private class Part(val left: Float, val top: Float, val right: Float, val bottom: Float, val onHead: Boolean = false)

private val counterweight = Part(-0.1f, -0.026f, -0.04f, 0.058f)
private val pivotBlock = Part(-0.052f, -0.058f, 0.042f, 0.088f)
private val sleeve = Part(0.034f, -0.0188f, 0.1f, 0.0188f)
private val tube = Part(0.09f, -0.0145f, ARM_LENGTH - 0.05f, 0.0145f)
private val collar = Part(ARM_LENGTH - 0.055f, -0.0175f, ARM_LENGTH + 0.004f, 0.0175f)
private val headshell = Part(-0.014f, -0.034f, 0.112f, 0.034f, onHead = true)
private val fingerLift = Part(0.054f, -0.072f, 0.08f, -0.024f, onHead = true)
private val cartridge = Part(0.04f, -0.026f, 0.168f, 0.026f, onHead = true)
private val parts = listOf(counterweight, pivotBlock, sleeve, tube, collar, headshell, fingerLift, cartridge)

/* Every part's corners at `degrees`, in fractions of the turntable's height. */
internal fun armParts(degrees: Float): List<List<Offset>> = parts.map { part ->
    listOf(Offset(part.left, part.top), Offset(part.right, part.top), Offset(part.right, part.bottom), Offset(part.left, part.bottom)).map { corner ->
        val onArm = if (part.onHead) Offset(ARM_LENGTH, 0f) + rotate(corner, HEAD_BEND) else corner
        armPivot + rotate(onArm, degrees) * ARM_UNIT
    }
}

private fun rotate(point: Offset, degrees: Float) = unit(degrees) * point.x + unit(degrees + 90f) * point.y

private fun restingArmArea(size: Size): Rect {
    val points = armParts(ARM_REST_DEGREES).flatten().map { it * size.height }
    val margin = max(3f, size.height * 0.006f)
    return Rect(points.minOf { it.x } - margin, points.minOf { it.y } - margin, points.maxOf { it.x } + margin, points.maxOf { it.y } + margin)
}

/* The arm swings onto the groove when music plays and back to its rest when it stops, then follows the track in
   visible steps. Its shadow and the arm are drawn once at rest and only turned about the pivot, so following the
   track never redraws them. */
@Composable
internal fun Tonearm(playing: Boolean, progress: () -> Float, look: TurntableLook) {
    val angle = rememberArmAngle(playing, progress)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                turnAboutPivot(angle.value)
                translationX = armShadowOffset.x * size.height
                translationY = armShadowOffset.y * size.height
            }
            .baked(alpha = ARM_SHADOW_ALPHA, region = ::restingArmArea) { drawTonearm(look, silhouette = true) },
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { turnAboutPivot(angle.value) }
            .baked(region = ::restingArmArea) { drawTonearm(look, silhouette = false) },
    )
}

private fun GraphicsLayerScope.turnAboutPivot(degrees: Float) {
    transformOrigin = TransformOrigin(armPivot.x * size.height / size.width, armPivot.y)
    rotationZ = degrees - ARM_REST_DEGREES
}

@Composable
private fun rememberArmAngle(playing: Boolean, progress: () -> Float): State<Float> {
    val motion = LocalEffects.current.motion
    val read by rememberUpdatedState(progress)
    val angle = remember { Animatable(if (playing) armDegreesFor(progress()) else ARM_REST_DEGREES) }
    LaunchedEffect(playing, motion) {
        if (!playing) {
            angle.moveTo(ARM_REST_DEGREES, motion)
            return@LaunchedEffect
        }
        var shown = armDegreesFor(read())
        angle.moveTo(shown, motion)
        while (true) {
            delay(ARM_CHECK_MILLIS)
            val next = armAngleShown(shown, armDegreesFor(read()))
            if (next != shown) {
                shown = next
                angle.moveTo(shown, motion)
            }
        }
    }
    return angle.asState()
}

private suspend fun Animatable<Float, AnimationVector1D>.moveTo(target: Float, motion: Boolean) {
    if (motion) animateTo(target, tween(ARM_SWING_MILLIS, easing = FastOutSlowInEasing)) else snapTo(target)
}

/* Shade side first, lit side last. */
private val aluminium = arrayOf(
    0.00f to Color(0xFF55585C), 0.10f to Color(0xFF6F7277), 0.30f to Color(0xFF8B8E93),
    0.52f to Color(0xFFA3A6AA), 0.66f to Color(0xFFBDC0C3), 0.76f to Color(0xFFD6D8DB),
    0.84f to Color(0xFFC3C5C8), 0.93f to Color(0xFF919498), 1.00f to Color(0xFF606368),
)
private val anodised = arrayOf(
    0.00f to Color(0xFF09090A), 0.40f to Color(0xFF161618), 0.68f to Color(0xFF26272A),
    0.80f to Color(0xFF3A3B3F), 0.90f to Color(0xFF242528), 1.00f to Color(0xFF0F0F11),
)
private val fingerLiftMetal = arrayOf(
    0.00f to Color(0xFF3C3E42), 0.55f to Color(0xFF7A7D82), 0.75f to Color(0xFFA9ACB0), 1.00f to Color(0xFF55585C),
)

private class Finish(val faceLit: Color, val faceShade: Color, val side: Color)

private val matte = Finish(Color(0xFF2B2C2F), Color(0xFF18191B), Color(0xFF0C0C0E))
private val capFinish = Finish(Color(0xFF303135), Color(0xFF1B1C1E), Color(0xFF0D0D0F))
private val shellFinish = Finish(Color(0xFFD6D8DB), Color(0xFF8B8E93), Color(0xFF55585C))
private val cartridgeFinish = Finish(Color(0xFF2E2F33), Color(0xFF141416), Color(0xFF070708))

/* The slab the arm stands on and the rest it lies on when stopped, drawn with the turntable, under the record. */
internal fun DrawScope.drawArmMount(look: TurntableLook) {
    val h = size.height
    val base = armBaseBounds.inHeights(h)
    val round = base.width / 2
    (1..5).forEach { step ->
        val grow = h * 0.004f * step
        drawRoundRect(
            color = look.shadow.copy(alpha = 0.075f),
            topLeft = Offset(base.left - grow + h * 0.005f, base.top - grow + h * 0.01f),
            size = Size(base.width + grow * 2, base.height + grow * 2),
            cornerRadius = CornerRadius(round + grow),
        )
    }
    drawRoundRect(
        brush = Brush.linearGradient(listOf(look.plinth, look.plinthShade, mix(look.plinthShade, look.shadow, 0.4f)), start = base.topLeft, end = base.bottomRight),
        topLeft = base.topLeft,
        size = base.size,
        cornerRadius = CornerRadius(round),
    )
    val hair = max(1f, h * 0.0016f)
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(look.edge.copy(alpha = 0.14f), look.edge.copy(alpha = 0.03f), Color.Transparent),
            start = base.topLeft,
            end = Offset(base.right, base.top + base.height * 0.6f),
        ),
        topLeft = base.topLeft + Offset(hair / 2, hair / 2),
        size = Size(base.width - hair, base.height - hair),
        cornerRadius = CornerRadius(round),
        style = Stroke(hair),
    )
    val rest = armRestCentre * h
    val r = ARM_REST_RADIUS * h
    drawCircle(look.shadow.copy(alpha = 0.5f), r * 1.1f, rest + Offset(r * 0.15f, r * 0.3f))
    drawCircle(Brush.linearGradient(listOf(metalLit, metalMid, metalShade), start = rest - Offset(r, r), end = rest + Offset(r, r)), r, rest)
    val cradle = unit(ARM_REST_DEGREES) * (r * 0.75f)
    drawLine(look.shadow, rest - cradle, rest + cradle, strokeWidth = r * 0.5f, cap = StrokeCap.Round)
}

/* The arm at rest, from its counterweight to its cartridge; `silhouette` draws only its shape, for its shadow. */
private fun DrawScope.drawTonearm(look: TurntableLook, silhouette: Boolean) {
    val u = ARM_UNIT * size.height
    val pivot = armPivot * size.height
    val hair = max(1f, u * 0.0024f)
    withTransform({
        translate(pivot.x, pivot.y)
        rotate(ARM_REST_DEGREES, Offset.Zero)
    }) {
        cylinder(tube, u, aluminium, silhouette)
        if (!silhouette) {
            val ao = 0.022f * u
            drawRect(
                brush = Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent, startX = 0.1f * u, endX = 0.1f * u + ao),
                topLeft = Offset(0.1f * u, tube.top * u),
                size = Size(ao, (tube.bottom - tube.top) * u),
            )
            drawRect(
                brush = Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f), startX = tube.right * u - ao, endX = tube.right * u),
                topLeft = Offset(tube.right * u - ao, tube.top * u),
                size = Size(ao, (tube.bottom - tube.top) * u),
            )
        }
        cylinder(collar, u, anodised, silhouette, round = 0.003f * u)
        cylinder(sleeve, u, anodised, silhouette, round = 0.003f * u)
        if (!silhouette) {
            listOf(collar.left, sleeve.right).forEach { x ->
                drawLine(Color.White.copy(alpha = 0.16f), Offset(x * u, -0.016f * u), Offset(x * u, 0.017f * u), strokeWidth = hair)
            }
        }
        box(pivotBlock, u, corner = 0.012f, depth = 0.011f * u, matte, silhouette, hair)
        if (!silhouette) {
            drawLine(Color.Black.copy(alpha = 0.55f), Offset(-0.006f * u, -0.046f * u), Offset(-0.006f * u, 0.086f * u), strokeWidth = hair * 1.4f)
            drawLine(Color.White.copy(alpha = 0.07f), Offset(-0.009f * u, -0.046f * u), Offset(-0.009f * u, 0.086f * u), strokeWidth = hair)
        }
        box(counterweight, u, corner = 0.01f, depth = 0.008f * u, capFinish, silhouette, hair)
        if (!silhouette) {
            (1..3).forEach { k ->
                val x = (-0.092f + k * 0.012f) * u
                drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, -0.016f * u), Offset(x, 0.054f * u), strokeWidth = hair)
            }
        }
        withTransform({
            translate(ARM_LENGTH * u, 0f)
            rotate(HEAD_BEND, Offset.Zero)
        }) {
            drawCartridge(look, u, silhouette, hair)
            drawLine(
                brush = if (silhouette) SolidColor(Color.Black) else Brush.linearGradient(*fingerLiftMetal, start = Offset(fingerLift.left * u, 0f), end = Offset(fingerLift.right * u, 0f)),
                start = Offset(0.06f * u, -0.03f * u),
                end = Offset(0.074f * u, -0.066f * u),
                strokeWidth = 0.0105f * u,
                cap = StrokeCap.Round,
            )
            box(headshell, u, corner = 0.009f, depth = 0.008f * u, shellFinish, silhouette, hair)
            if (!silhouette) {
                drawLine(Color.Black.copy(alpha = 0.5f), Offset(0.014f * u, -0.026f * u), Offset(0.014f * u, 0.03f * u), strokeWidth = hair)
                listOf(-0.015f, 0.015f).forEach { across -> drawScrew(Offset(0.078f * u, across * u), 0.0075f * u) }
            }
        }
    }
}

/* The cartridge under the headshell, standing out past its front: a black body with a band in the theme's accent,
   and the stylus guard at its tip, over the point where the stylus meets the record. */
private fun DrawScope.drawCartridge(look: TurntableLook, u: Float, silhouette: Boolean, hair: Float) {
    box(cartridge, u, corner = 0.006f, depth = if (silhouette) 0f else 0.007f * u, cartridgeFinish, silhouette, hair)
    if (silhouette) return
    drawRect(look.pilot, topLeft = Offset((headshell.right + 0.008f) * u, (cartridge.top + 0.007f) * u), size = Size(0.01f * u, (cartridge.bottom - cartridge.top - 0.014f) * u))
    val guard = Rect(
        left = (STYLUS_ALONG - 0.01f) * u,
        top = -0.014f * u,
        right = (cartridge.right - 0.004f) * u,
        bottom = 0.014f * u,
    )
    drawRoundRect(Color(0xFF3A3B3F), guard.topLeft, guard.size, CornerRadius(0.004f * u))
    drawLine(Color.White.copy(alpha = 0.25f), guard.topLeft, Offset(guard.left, guard.bottom), strokeWidth = hair)
}

private fun DrawScope.drawScrew(centre: Offset, radius: Float) {
    drawCircle(Brush.linearGradient(listOf(metalLit, metalShade), start = centre - Offset(radius, radius), end = centre + Offset(radius, radius)), radius, centre)
    drawLine(Color.Black.copy(alpha = 0.6f), centre - Offset(radius * 0.7f, 0f), centre + Offset(radius * 0.7f, 0f), strokeWidth = max(1f, radius * 0.3f))
}

/* A turned part along the arm, shaded across by `stops`. */
private fun DrawScope.cylinder(part: Part, u: Float, stops: Array<Pair<Float, Color>>, silhouette: Boolean, round: Float = 0f) {
    drawRoundRect(
        brush = if (silhouette) SolidColor(Color.Black) else Brush.verticalGradient(*stops, startY = part.top * u, endY = part.bottom * u),
        topLeft = Offset(part.left * u, part.top * u),
        size = Size((part.right - part.left) * u, (part.bottom - part.top) * u),
        cornerRadius = CornerRadius(round),
    )
}

/* A block seen from above: its top face lit from the light's side, a sliver of its side showing on the far sides. */
private fun DrawScope.box(part: Part, u: Float, corner: Float, depth: Float, finish: Finish, silhouette: Boolean, hair: Float) {
    val left = part.left * u
    val top = part.top * u
    val right = part.right * u
    val bottom = part.bottom * u
    val radius = CornerRadius(corner * u)
    if (silhouette) {
        drawRoundRect(Color.Black, Offset(left, top), Size(right - left, bottom - top), radius)
        return
    }
    drawRoundRect(finish.side, Offset(left, top), Size(right - left, bottom - top), radius)
    val faceTopLeft = Offset(left, top + depth)
    val faceSize = Size(right - left - depth, bottom - top - depth)
    drawRoundRect(
        brush = Brush.linearGradient(listOf(finish.faceLit, finish.faceShade), start = Offset(left, bottom), end = Offset(right, top)),
        topLeft = faceTopLeft,
        size = faceSize,
        cornerRadius = radius,
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f), Color.Transparent),
            start = Offset(left, bottom),
            end = Offset(right - depth, top + depth),
        ),
        topLeft = faceTopLeft + Offset(hair / 2, hair / 2),
        size = Size(faceSize.width - hair, faceSize.height - hair),
        cornerRadius = radius,
        style = Stroke(hair),
    )
}
