package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.spokenTime
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.LocalFocusShows
import kotlin.math.abs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TICK_MILLIS = 250L
private const val SKIP_REPEAT_MILLIS = 300L
private const val SEEK_ANSWER_MILLIS = 2_000L
private const val SEEK_NEAR_SECONDS = 2.0
private const val TOLD_EVERY_SECONDS = 10
val ProgressBarHeight = 24.dp
private val trackHeight = 4.dp
private val trackHeightFocused = 8.dp
private val thumbRadius = 8.dp
private val ringOutset = CasaSpace.control

/* `position` is another one for another track: it is read at once then, so no title stands over the last one's position. */
@Composable
fun rememberPosition(position: () -> Double): State<Double> {
    val state = remember(position) { mutableDoubleStateOf(position()) }
    WhileShown(state) {
        while (true) {
            state.doubleValue = position()
            delay(TICK_MILLIS)
        }
    }
    return state
}

/* An effect alone goes on behind other apps and with the screen off, for as long as the process is kept for the media controls. */
@Composable
internal fun WhileShown(vararg keys: Any?, block: suspend () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { block() } }
}

@Composable
fun ProgressBar(
    position: State<Double>,
    duration: Int,
    seekable: Boolean,
    skipSeconds: Int,
    onSkip: (Int) -> Unit,
    onSeek: (seconds: Int) -> Unit,
    down: FocusRequester,
    modifier: Modifier = Modifier,
    scrub: Scrub = remember { Scrub() },
) {
    val colors = CasaTheme.colors
    var hasFocus by remember { mutableStateOf(false) }
    val focused = hasFocus && LocalFocusShows.current
    val scale by animateFloatAsState(if (focused) CasaFocus.FOCUSED_SCALE_WIDE else 1f, label = "barScale")
    val throttle = rememberKeyThrottle(SKIP_REPEAT_MILLIS)
    var width by remember { mutableIntStateOf(0) }
    val touch = byTouch()
    val seek by rememberUpdatedState(onSeek)
    // Whole pixels, so a position tick that moves the bar by less than one draws nothing.
    val filled by remember(position, duration, scrub) {
        derivedStateOf { ((scrub.place ?: (position.value / duration)).coerceIn(0.0, 1.0) * width).roundToInt() }
    }
    val second = { shownSeconds(position, duration, scrub).toInt().coerceIn(0, duration) }
    /* A screen reader speaks every change of this while it rests on the bar, so it does not follow each second. */
    var told by remember(position, duration) { mutableIntStateOf(Snapshot.withoutReadObservation(second)) }
    LaunchedEffect(position, duration, scrub) {
        snapshotFlow(second).collect { if (scrub.place != null || abs(it - told) >= TOLD_EVERY_SECONDS) told = it }
    }
    val resources = LocalResources.current
    val name = stringResource(R.string.now_playing_position)
    /* Here and not with the gesture: the controls may hide, and the gesture with them, before the player has answered. */
    val current by rememberUpdatedState(position)
    LaunchedEffect(scrub, scrub.asked, duration) {
        val asked = scrub.asked ?: return@LaunchedEffect
        withTimeoutOrNull(SEEK_ANSWER_MILLIS) { snapshotFlow { current.value }.first { abs(it - asked * duration) < SEEK_NEAR_SECONDS } }
        scrub.answered()
    }
    val raised = focused || scrub.place != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(ProgressBarHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { hasFocus = it.isFocused }
            .focusProperties {
                canFocus = seekable && !touch
                this.down = down
            }
            .onKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -skipSeconds
                    Key.DirectionRight -> skipSeconds
                    else -> return@onKeyEvent false
                }
                if (throttle.accepts(event)) onSkip(step)
                true
            }
            .focusable()
            .semantics {
                contentDescription = name
                stateDescription = resources.getString(R.string.now_playing_position_of, resources.spokenTime(told.toDouble()), resources.spokenTime(duration.toDouble()))
                progressBarRangeInfo = ProgressBarRangeInfo(told.toFloat(), 0f..duration.toFloat(), steps = (duration / skipSeconds - 1).coerceAtLeast(0))
                if (seekable) setProgress { target ->
                    val to = (second() + target.roundToInt() - told).coerceIn(0, duration - 1)
                    scrub.goTo(to.toDouble() / duration)
                    seek(to)
                    true
                }
            }
            .onSizeChanged { width = it.width }
            .then(if (seekable) Modifier.scrubs(scrub, { current.value / duration }) { seek(secondsAt(it, duration)) } else Modifier)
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

private fun shownSeconds(position: State<Double>, duration: Int, scrub: Scrub): Double = scrub.place?.let { it * duration } ?: position.value

@Composable
fun ElapsedTime(position: State<Double>, duration: Int, scrub: Scrub, modifier: Modifier = Modifier) {
    val text by remember(position, duration, scrub) { derivedStateOf { formatTime(shownSeconds(position, duration, scrub)) } }
    Text(text = text, style = CasaType.timecode, color = CasaTheme.colors.textSecondary, modifier = modifier)
}

/* A touch goes to its place; a drag moves the place by as much as the finger moves, and the music follows when it goes
   up. */
private fun Modifier.scrubs(scrub: Scrub, playing: () -> Double, onSeek: (Double) -> Unit): Modifier = pointerInput(scrub) {
    try {
        coroutineScope {
            /* The gestures are first asked for by the first finger itself: one started later than that would miss it. */
            launch(start = CoroutineStart.UNDISPATCHED) { detectTapGestures { at -> onSeek(scrub.goTo((at.x / size.width).toDouble())) } }
            detectHorizontalDragGestures(
                onDragStart = { scrub.hold(playing()) },
                onDragEnd = { scrub.letGo()?.let(onSeek) },
                onDragCancel = scrub::drop,
                onHorizontalDrag = { event, by ->
                    event.consume()
                    scrub.move((by / size.width).toDouble())
                },
            )
        }
    } finally {
        scrub.drop()
    }
}
