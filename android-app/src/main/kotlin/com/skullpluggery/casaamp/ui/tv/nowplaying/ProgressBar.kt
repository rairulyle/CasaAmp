package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.formatTime
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val SKIP_SECONDS = 10
private const val TICK_MILLIS = 250L
private const val SKIP_REPEAT_MILLIS = 300L
private const val SEEK_ANSWER_MILLIS = 2_000L
private const val SEEK_NEAR_SECONDS = 2.0
val ProgressBarHeight = 24.dp
private val trackHeight = 4.dp
private val trackHeightFocused = 8.dp
private val thumbRadius = 8.dp
private val ringOutset = CasaSpace.control

@Composable
fun rememberPosition(position: () -> Double): State<Double> {
    val read by rememberUpdatedState(position)
    return produceState(initialValue = position()) {
        while (true) {
            value = read()
            delay(TICK_MILLIS)
        }
    }
}

@Composable
fun ProgressBar(
    position: State<Double>,
    duration: Int,
    seekable: Boolean,
    onSkip: (Int) -> Unit,
    onSeek: (seconds: Int) -> Unit,
    down: FocusRequester,
    modifier: Modifier = Modifier,
    scrub: Scrub = remember { Scrub() },
) {
    val colors = CasaTheme.colors
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) CasaFocus.FOCUSED_SCALE_WIDE else 1f, label = "barScale")
    val throttle = rememberKeyThrottle(SKIP_REPEAT_MILLIS)
    var width by remember { mutableIntStateOf(0) }
    val touch = byTouch()
    val seek by rememberUpdatedState(onSeek)
    // Whole pixels, so a position tick that moves the bar by less than one draws nothing.
    val filled by remember(position, duration, scrub) {
        derivedStateOf { ((scrub.position ?: (position.value / duration)).coerceIn(0.0, 1.0) * width).roundToInt() }
    }
    val raised = focused || scrub.position != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(ProgressBarHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .focusProperties {
                canFocus = seekable && !touch
                this.down = down
            }
            .onKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -SKIP_SECONDS
                    Key.DirectionRight -> SKIP_SECONDS
                    else -> return@onKeyEvent false
                }
                if (throttle.accepts(event)) onSkip(step)
                true
            }
            .focusable()
            .onSizeChanged { width = it.width }
            .then(if (seekable) Modifier.scrubs(scrub, position, duration) { seek(it) } else Modifier)
            .drawBehind {
                val played = filled.toFloat()
                val track = (if (raised) trackHeightFocused else trackHeight).toPx()
                val top = (size.height - track) / 2
                val corner = CornerRadius(track / 2)
                drawRoundRect(colors.track, Offset(0f, top), Size(size.width, track), corner)
                drawRoundRect(colors.text, Offset(0f, top), Size(played, track), corner)
                if (raised || touch && seekable) drawCircle(colors.text, thumbRadius.toPx(), Offset(played, size.height / 2))
                if (focused) {
                    val outset = ringOutset.toPx()
                    val ring = CasaSpace.focusRingWidth.toPx()
                    drawRoundRect(
                        color = colors.focus,
                        topLeft = Offset(-outset, -ring),
                        size = Size(size.width + outset * 2, size.height + ring * 2),
                        cornerRadius = CornerRadius(size.height),
                        style = Stroke(ring),
                    )
                }
            },
    )
}

/* Where a finger holds the bar, as a part of the track; null while none does. */
@Stable
class Scrub {
    var position by mutableStateOf<Double?>(null)
        internal set
}

/* A drag moves the place from where it is, by as much as the finger moves; the music follows when the finger goes up. The
   player answers a moment later, so the bar stays there until it does. A touch without a drag goes to that place. */
private fun Modifier.scrubs(scrub: Scrub, position: State<Double>, duration: Int, onSeek: (Int) -> Unit): Modifier = pointerInput(scrub, duration) {
    val release = {
        scrub.position?.let { onSeek((it * duration).toInt()) }
    }
    coroutineScope {
        launch {
            detectTapGestures { at ->
                scrub.position = (at.x / size.width).toDouble().coerceIn(0.0, 1.0)
                release()
                launch { settle(scrub, position, duration) }
            }
        }
        detectHorizontalDragGestures(
            onDragStart = { scrub.position = (position.value / duration).coerceIn(0.0, 1.0) },
            onDragEnd = {
                release()
                launch { settle(scrub, position, duration) }
            },
            onDragCancel = { scrub.position = null },
            onHorizontalDrag = { event, by ->
                event.consume()
                scrub.position = scrub.position?.let { (it + by / size.width).coerceIn(0.0, 1.0) }
            },
        )
    }
}

private suspend fun settle(scrub: Scrub, position: State<Double>, duration: Int) {
    val asked = scrub.position ?: return
    withTimeoutOrNull(SEEK_ANSWER_MILLIS) { snapshotFlow { position.value }.first { abs(it - asked * duration) < SEEK_NEAR_SECONDS } }
    if (scrub.position == asked) scrub.position = null
}

@Composable
fun ElapsedTime(position: State<Double>, duration: Int, scrub: Scrub, modifier: Modifier = Modifier) {
    val text by remember(position, duration, scrub) { derivedStateOf { formatTime(scrub.position?.let { it * duration } ?: position.value) } }
    Text(text = text, style = CasaType.timecode, color = CasaTheme.colors.textSecondary, modifier = modifier)
}
