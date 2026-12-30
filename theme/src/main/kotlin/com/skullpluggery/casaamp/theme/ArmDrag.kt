/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArm.kt (onArm: where the arm can be taken; that it
 * turns by as much as the finger does round the pivot, the ticks, the times of its lift; drawTimeArc and timeLabel: the
 * track as an arc outside the stylus's path with a time at each end), licensed under the GNU General Public License,
 * version 3. Changed for CasaAmp, 2026: only the arm is taken, by a movement across it, so a tap, a hold and a pull along it stay
 * what they are elsewhere on the player; an arm on its rest can be laid on the record; and the arc shows only while the arm
 * is held.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.model.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/* What dragging the arm does to the music. One is there only for a track of a known length that can be sought in. */
interface ArmDrag {
    /* The track's length. */
    val seconds: Int

    /* The arm is held over this place, 0 to 1. Nothing is sought yet. */
    fun hold(progress: Float)

    /* It was let go on the record: the music goes where it was held last. */
    fun letGo()

    /* It was let go beside the record, or taken from the finger: the music goes on as it was. */
    fun drop()
}

private val grabRoom = 26.dp
private const val ARM_SLOP = 0.5f

/* Less than this is a finger that only touched the arm. */
private const val LEAST_TURN_DEGREES = 0.4f
private const val LIFT_MILLIS = 180
private const val STAYS_MILLIS = 450L
private const val SINK_MILLIS = 320
private const val SECONDS_PER_TICK = 10

/* In arm units, from the pivot: just outside the stylus's path. */
private const val ARC_RADIUS = 1.03f * ARM_UNIT
private val arcThickness = 5.dp
private const val ARC_TRACK_ALPHA = 0.32f
private const val TIME_GAP_DEGREES = 3.5f

/* The arm under a finger: it turns with it from where it was taken, no further than its last groove, and back to the first
   one, or to its rest if it was taken from there. */
internal class ArmGrip(taken: Float, finger: Float) {
    private val between = taken - finger
    private val least = if (taken < armDegreesFor(0f)) ARM_REST_DEGREES else armDegreesFor(0f)

    fun degreesAt(finger: Float): Float = (finger + between).coerceIn(least, armDegreesFor(1f))
}

/* The place in the track under the stylus. Null beside the record. */
internal fun armPlaceAt(degrees: Float): Float? = if (degrees < armDegreesFor(0f) - 0.01f) null else armProgressAt(degrees)

@Stable
internal class ArmHold {
    var held by mutableStateOf(false)
        private set
    var degrees by mutableFloatStateOf(0f)
        private set
    val lift = Animatable(0f)

    fun at(degrees: Float) {
        this.degrees = degrees
        held = true
    }

    fun over() {
        held = false
    }

    suspend fun ease(motion: Boolean) {
        when {
            held -> if (motion) lift.animateTo(1f, tween(LIFT_MILLIS)) else lift.snapTo(1f)
            lift.value > 0f -> {
                delay(STAYS_MILLIS)
                if (motion) lift.animateTo(0f, tween(SINK_MILLIS)) else lift.snapTo(0f)
            }
        }
    }
}

/* A finger takes the arm by moving across it. Moving along it is a pull at what the player lies in, and a finger that does
   not move is a tap or a hold: these are left to the others. The arm is taken after less of a way than they need, since
   a slow start would else become a hold, and it is not taken any more once it is one. */
internal fun Modifier.dragsArm(drag: ArmDrag, hold: ArmHold, angle: () -> Float, haptics: HapticFeedback, turn: suspend (Float) -> Unit): Modifier = pointerInput(drag, hold) {
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!onArm(down.position / size.height.toFloat(), angle(), grabRoom.toPx() / size.height)) return@awaitEachGesture
            val taken = movedAcross(down, angle()) ?: return@awaitEachGesture
            val grip = ArmGrip(angle(), fingerDegrees(taken.position / size.height.toFloat()))
            follow(taken, grip, drag, hold, haptics, this@coroutineScope, turn)
        }
    }
}

private suspend fun AwaitPointerEventScope.follow(taken: PointerInputChange, grip: ArmGrip, drag: ArmDrag, hold: ArmHold, haptics: HapticFeedback, scope: CoroutineScope, turn: suspend (Float) -> Unit) {
    var place: Float? = null
    var tick: Int? = null
    var letGo = false
    var turned = false
    val from = grip.degreesAt(fingerDegrees(taken.position / size.height.toFloat()))
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    val move = { change: PointerInputChange ->
        change.consume()
        val degrees = grip.degreesAt(fingerDegrees(change.position / size.height.toFloat()))
        hold.at(degrees)
        if (abs(degrees - from) >= LEAST_TURN_DEGREES) turned = true
        scope.launch { turn(degrees) }
        place = armPlaceAt(degrees)
        place?.let { at ->
            drag.hold(at)
            val now = (at * drag.seconds).toInt() / SECONDS_PER_TICK
            if (tick != null && tick != now) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            tick = now
        } ?: drag.drop()
    }
    try {
        move(taken)
        letGo = drag(taken.id, move) && turned && place != null
    } finally {
        if (letGo) drag.letGo() else drag.drop()
        hold.over()
    }
}

private suspend fun AwaitPointerEventScope.movedAcross(down: PointerInputChange, degrees: Float): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed || change.isConsumed || event.changes.size > 1) return null
        val moved = change.position - down.position
        if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) return null
        if (moved.getDistance() >= viewConfiguration.touchSlop * ARM_SLOP) return change.takeIf { isAcrossArm(moved, degrees) }
    }
}

internal fun isAcrossArm(moved: Offset, degrees: Float): Boolean {
    val along = unit(degrees)
    return abs(moved.x * along.y - moved.y * along.x) >= abs(moved.x * along.x + moved.y * along.y)
}

/* The time under the stylus where the track starts, and its length where it ends. */
@Composable
internal fun ArmTimes(drag: ArmDrag, hold: ArmHold) {
    val motion = LocalEffects.current.motion
    val measurer = rememberTextMeasurer()
    LaunchedEffect(hold, hold.held, motion) { hold.ease(motion) }
    Spacer(modifier = Modifier.fillMaxSize().drawBehind { if (hold.lift.value > 0f) drawTimes(drag.seconds, hold.degrees, hold.lift.value, measurer) })
}

private fun DrawScope.drawTimes(seconds: Int, degrees: Float, alpha: Float, measurer: TextMeasurer) {
    val h = size.height
    val radius = ARC_RADIUS * h
    val corner = armPivot * h - Offset(radius, radius)
    val box = Size(radius * 2, radius * 2)
    val from = armDegreesFor(0f)
    val start = from + stylusDegrees
    val sweep = armDegreesFor(1f) - from
    val stroke = Stroke(arcThickness.toPx(), cap = StrokeCap.Round)
    drawArc(Color.White.copy(alpha = ARC_TRACK_ALPHA * alpha), start, sweep, useCenter = false, topLeft = corner, size = box, style = stroke)
    drawArc(Color.White.copy(alpha = alpha), start, (degrees - from).coerceIn(0.01f, sweep), useCenter = false, topLeft = corner, size = box, style = stroke)
    drawTime(formatTime((armPlaceAt(degrees) ?: 0f) * seconds.toDouble()), start - TIME_GAP_DEGREES, radius, alpha, measurer)
    drawTime(formatTime(seconds.toDouble()), start + sweep + TIME_GAP_DEGREES, radius, alpha, measurer)
}

private fun DrawScope.drawTime(time: String, degrees: Float, radius: Float, alpha: Float, measurer: TextMeasurer) {
    val text = measurer.measure(time, CasaType.badge.copy(color = Color.White))
    val at = armPivot * size.height + unit(degrees) * radius
    rotate(degrees - 90f, at) { drawText(text, alpha = alpha, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f)) }
}
