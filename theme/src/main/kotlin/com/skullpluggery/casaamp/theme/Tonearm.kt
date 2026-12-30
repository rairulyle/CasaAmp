/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320 (the same in 7fdce1d79c68f3be92aa0673cb66480d93a27218), files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (the arm's proportions and parts,
 * drawTonearm, cylinder, box, drawArmBase and their metal finishes) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArm.kt (the stylus reach and
 * tubeDegreesFor, which turns the arm to put the stylus a given distance from the record's centre) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt (the turntable's record size, which sets
 * the arm's size against the record), licensed under the GNU General Public License, version 3. Changed for
 * CasaAmp, 2026: laid out on a plinth, with a rest beside the platter and a cartridge
 * under the headshell; held and dragged in ArmDrag.kt; the arm follows the track only in visible steps; the arm and its
 * shadow are baked into images that only turn.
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.LocalHapticFeedback
import com.skullpluggery.casaamp.core.playback.ArmPlace
import com.skullpluggery.casaamp.core.playback.ArmTravel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

internal val armPivot = Offset(0.786f, 0.1f)

/* At this angle (0 = right, 90 = down) the arm hangs clear of the platter. */
internal const val ARM_REST_DEGREES = 86f

/* The arm's parts are measured in arm units, as in Mochy's drawing. */
internal const val ARM_UNIT = RECORD_RADIUS / 0.703f
private const val ARM_LENGTH = 0.876f
private const val HEAD_BEND = 27f
private const val STYLUS_ALONG = 0.145f
private const val HEAD_LENGTH = 0.168f
private const val TUBE_FROM = 0.12f

/* Where the stylus runs, as fractions of the record's radius: the lead-in at the start of a track, the last groove, short of the label, at its end. */
internal const val OUTER_GROOVE = 0.92f
internal const val INNER_GROOVE = RUN_OUT + 0.035f

/* The arm follows the track in steps this big: each moves the stylus a few pixels, so it reads as movement. */
internal const val ARM_STEP_DEGREES = 0.25f
private const val REACH_STEPS = 20
private const val ARM_CHECK_MILLIS = 250L
private const val ARM_SWING_MILLIS = 900
/* An arm that is held stands a little higher. */
private const val LIFTED_SHADOW = 1f
private const val LIFTED_SCALE = 0.012f
private const val ARM_SHADOW_ALPHA = 0.42f
internal val armShadowOffset = Offset(0.01f, 0.018f)

/* The parts beside the arm stand clear of the platter's rim. The armrest is on the resting tube's line, so the arm parks in it. */
internal const val ARM_BASE_RADIUS = 0.088f
internal val armRestCentre = armPivot + unit(ARM_REST_DEGREES) * 0.17f
internal const val ARM_REST_RADIUS = 0.024f
internal const val CRADLE_HALF_WIDTH = 0.0139f
internal val cueLeverPivot = Offset(0.85f, 0.165f)
internal val cueLeverTip = Offset(0.863f, 0.268f)
internal const val CUE_LEVER_RADIUS = 0.013f

private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
private fun deg(radians: Float) = Math.toDegrees(radians.toDouble()).toFloat()
internal fun unit(degrees: Float) = Offset(cos(rad(degrees)), sin(rad(degrees)))

private val stylusReach = hypot(ARM_LENGTH + STYLUS_ALONG * cos(rad(HEAD_BEND)), STYLUS_ALONG * sin(rad(HEAD_BEND))) * ARM_UNIT
internal val stylusDegrees = deg(atan2(STYLUS_ALONG * sin(rad(HEAD_BEND)), ARM_LENGTH + STYLUS_ALONG * cos(rad(HEAD_BEND))))

private val toSpindle = spindle - armPivot
private val spindleDegrees = deg(atan2(toSpindle.y, toSpindle.x))
private val travel = ArmTravel(stylusReach, toSpindle.getDistance(), first = OUTER_GROOVE * RECORD_RADIUS, last = INNER_GROOVE * RECORD_RADIUS)

/* The tube's angle (0 = right, 90 = down) that puts the stylus on the groove for `progress` through the track. */
internal fun armDegreesFor(progress: Float): Float = spindleDegrees - travel.turnAt(progress) - stylusDegrees

internal fun armProgressAt(degrees: Float): Float = travel.progressAt(spindleDegrees - stylusDegrees - degrees)

/* Where a finger is, seen from the pivot. */
internal fun fingerDegrees(at: Offset): Float = (at - armPivot).let { deg(atan2(it.y, it.x)) }

/* Whether `at` is on the tube or the head, give or take `room`. Not on the block over the pivot, which is the player's. */
internal fun onArm(at: Offset, degrees: Float, room: Float): Boolean {
    val along = unit(degrees)
    val head = armPivot + along * (ARM_LENGTH * ARM_UNIT) + unit(degrees + HEAD_BEND) * (HEAD_LENGTH / 2 * ARM_UNIT)
    val from = at - armPivot
    val down = from.x * along.x + from.y * along.y
    return (at - head).getDistance() < HEAD_LENGTH / 2 * ARM_UNIT + room / 2 ||
        down in TUBE_FROM * ARM_UNIT..ARM_LENGTH * ARM_UNIT && abs(from.y * along.x - from.x * along.y) < room
}

internal fun stylusAt(degrees: Float): Offset =
    armPivot + unit(degrees) * (ARM_LENGTH * ARM_UNIT) + unit(degrees + HEAD_BEND) * (STYLUS_ALONG * ARM_UNIT)

internal fun armAngleShown(shown: Float, target: Float): Float = if (abs(target - shown) >= ARM_STEP_DEGREES) target else shown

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

/* All that the arm and what is mounted for it take, wherever it is between its rest and the last groove. */
internal val armReach: Rect by lazy {
    val sweep = (0..REACH_STEPS).flatMap { armParts(ARM_REST_DEGREES + (armDegreesFor(1f) - ARM_REST_DEGREES) * it / REACH_STEPS).flatten() }
    val mounts = listOf(armPivot to ARM_BASE_RADIUS, armRestCentre to ARM_REST_RADIUS, cueLeverPivot to CUE_LEVER_RADIUS, cueLeverTip to CUE_LEVER_RADIUS)
        .flatMap { (centre, radius) -> Rect(centre, radius).let { listOf(it.topLeft, it.bottomRight) } }
    (sweep + mounts).let { points -> Rect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y }) }
}

private fun restingArmArea(size: Size): Rect {
    val points = armParts(ARM_REST_DEGREES).flatten().map { it * size.height }
    val margin = max(3f, size.height * 0.006f)
    return Rect(points.minOf { it.x } - margin, points.minOf { it.y } - margin, points.maxOf { it.x } + margin, points.maxOf { it.y } + margin)
}

/* The arm swings onto the groove when music plays and back to its rest when it stops, and follows the track in
   visible steps. Its shadow and the arm are drawn once at rest and only turned about the pivot, so following the
   track never redraws them. The shadow is only the arm's shape, the same in every look. */
@Composable
internal fun Tonearm(arm: ArmPlace, progress: () -> Float, look: TurntableLook, drag: ArmDrag?) {
    val hold = remember { ArmHold() }
    val angle = rememberArmAngle(rememberOnRecord(arm), progress, hold)
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                turnAboutPivot(angle.value)
                val off = size.height * (1f + LIFTED_SHADOW * hold.lift.value)
                translationX = armShadowOffset.x * off
                translationY = armShadowOffset.y * off
            }
            .baked(key = Unit, alpha = ARM_SHADOW_ALPHA, region = ::restingArmArea) { drawTonearm(look, silhouette = true) },
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                turnAboutPivot(angle.value)
                scaleX = 1f + LIFTED_SCALE * hold.lift.value
                scaleY = scaleX
            }
            .baked(key = look, region = ::restingArmArea) { drawTonearm(look, silhouette = false) },
    )
    if (drag != null) {
        ArmTimes(drag, hold)
        Box(modifier = Modifier.fillMaxSize().dragsArm(drag, hold, { angle.value }, haptics) { angle.snapTo(it) })
    }
}

private fun GraphicsLayerScope.turnAboutPivot(degrees: Float) {
    transformOrigin = TransformOrigin(armPivot.x * size.height / size.width, armPivot.y)
    rotationZ = degrees - ARM_REST_DEGREES
}

/* One that is first seen while a track is starting lies on the record: a skip is the likeliest start. */
@Composable
private fun rememberOnRecord(arm: ArmPlace): Boolean {
    val last = remember { booleanArrayOf(true) }
    val onRecord = arm.onRecord(before = last[0])
    SideEffect { last[0] = onRecord }
    return onRecord
}

@Composable
private fun rememberArmAngle(onRecord: Boolean, progress: () -> Float, hold: ArmHold): Animatable<Float, AnimationVector1D> {
    val motion = LocalEffects.current.motion
    val read by rememberUpdatedState(progress)
    val angle = remember { Animatable(if (onRecord) armDegreesFor(progress()) else ARM_REST_DEGREES) }
    val held = hold.held
    LaunchedEffect(onRecord, motion, held) {
        if (held) return@LaunchedEffect
        if (!onRecord) {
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
    return angle
}

private suspend fun Animatable<Float, AnimationVector1D>.moveTo(target: Float, motion: Boolean) {
    if (motion) animateTo(target, tween(ARM_SWING_MILLIS, easing = FastOutSlowInEasing)) else snapTo(target)
}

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

/* What the arm needs around it, drawn with the turntable, under the record. */
internal fun DrawScope.drawArmMount(look: TurntableLook) {
    drawArmBase(look)
    drawCueLever(look)
    drawArmRest(look)
}

private fun DrawScope.drawArmBase(look: TurntableLook) {
    val h = size.height
    val centre = armPivot * h
    val r = ARM_BASE_RADIUS * h
    (1..5).forEach { step -> drawCircle(look.shadow.copy(alpha = 0.075f), r + h * 0.003f * step, centre + Offset(h * 0.004f, h * 0.008f)) }
    drawCircle(
        brush = Brush.linearGradient(listOf(look.plinthLit, look.plinthShade, mix(look.plinthShade, look.shadow, 0.4f)), start = centre - Offset(r, r), end = centre + Offset(r, r)),
        radius = r,
        center = centre,
    )
    val hair = max(1f, h * 0.0016f)
    listOf(r - hair / 2 to 0.2f, r * 0.88f to 0.09f).forEach { (ring, alpha) ->
        drawCircle(
            brush = Brush.linearGradient(listOf(look.edge.copy(alpha = alpha), Color.Transparent), start = centre - Offset(r, r), end = centre + Offset(r, r)),
            radius = ring,
            center = centre,
            style = Stroke(hair),
        )
    }
}

private fun DrawScope.drawCueLever(look: TurntableLook) {
    val h = size.height
    val from = cueLeverPivot * h
    val to = cueLeverTip * h
    val r = CUE_LEVER_RADIUS * h
    val thick = r * 0.55f
    val grip = from + (to - from) * 0.72f
    val shadow = Offset(h * 0.004f, h * 0.007f)
    drawLine(look.shadow.copy(alpha = 0.4f), from + shadow, to + shadow, strokeWidth = thick * 1.6f, cap = StrokeCap.Round)
    drawCircle(look.shadow.copy(alpha = 0.4f), r, from + shadow)
    drawLine(Brush.horizontalGradient(listOf(metalLit, metalShade), startX = from.x - thick / 2, endX = to.x + thick / 2), from, grip, strokeWidth = thick)
    drawLine(matte.side, grip, to, strokeWidth = thick * 1.6f, cap = StrokeCap.Round)
    drawMatteDisc(from, r)
}

private fun DrawScope.drawMatteDisc(centre: Offset, radius: Float) {
    drawCircle(Brush.linearGradient(listOf(matte.faceLit, matte.faceShade), start = centre - Offset(radius, radius), end = centre + Offset(radius, radius)), radius, centre)
    drawCircle(Color.White.copy(alpha = 0.16f), radius, centre, style = Stroke(max(1f, size.height * 0.0014f)))
}

/* A post with a cradle open towards the viewer, its two arms on either side of the resting tube, and its clamp swung open. */
private fun DrawScope.drawArmRest(look: TurntableLook) {
    val h = size.height
    val centre = armRestCentre * h
    val r = ARM_REST_RADIUS * h
    val inside = CRADLE_HALF_WIDTH * h
    val wall = r * 0.3f
    val long = r * 1.1f
    val shadow = Offset(h * 0.004f, h * 0.007f)
    drawCircle(look.shadow.copy(alpha = 0.5f), r * 1.08f, centre + shadow)
    drawMatteDisc(centre, r)
    withTransform({
        translate(centre.x, centre.y)
        rotate(ARM_REST_DEGREES, Offset.Zero)
    }) {
        drawRect(Brush.verticalGradient(listOf(metalShade, matte.faceLit), startY = -inside, endY = inside), Offset(-long / 2, -inside), Size(long, inside * 2))
        listOf(-inside - wall, inside).forEach { across ->
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(metalLit, metalMid, metalShade), startY = across, endY = across + wall),
                topLeft = Offset(-long / 2, across),
                size = Size(long, wall),
                cornerRadius = CornerRadius(wall / 2),
            )
        }
        drawLine(metalMid, Offset(0f, -inside - wall / 2), Offset(long * 0.35f, -inside - wall - r * 0.7f), strokeWidth = wall * 0.7f, cap = StrokeCap.Round)
    }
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

/* It stands out past the headshell's front so it reads as a cartridge at TV distance. */
private fun DrawScope.drawCartridge(look: TurntableLook, u: Float, silhouette: Boolean, hair: Float) {
    box(cartridge, u, corner = 0.006f, depth = if (silhouette) 0f else 0.007f * u, cartridgeFinish, silhouette, hair)
    if (silhouette) return
    drawRect(look.stripe, topLeft = Offset((headshell.right + 0.008f) * u, (cartridge.top + 0.007f) * u), size = Size(0.01f * u, (cartridge.bottom - cartridge.top - 0.014f) * u))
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

private fun DrawScope.cylinder(part: Part, u: Float, stops: Array<Pair<Float, Color>>, silhouette: Boolean, round: Float = 0f) {
    drawRoundRect(
        brush = if (silhouette) SolidColor(Color.Black) else Brush.verticalGradient(*stops, startY = part.top * u, endY = part.bottom * u),
        topLeft = Offset(part.left * u, part.top * u),
        size = Size((part.right - part.left) * u, (part.bottom - part.top) * u),
        cornerRadius = CornerRadius(round),
    )
}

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
