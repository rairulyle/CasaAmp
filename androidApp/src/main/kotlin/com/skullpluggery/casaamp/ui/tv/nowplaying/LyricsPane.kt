package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.NOW_PLAYING_DIM
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

private const val TICK_MILLIS = 250L
private const val MOVE_MILLIS = 450
private const val FAR_ALPHA = 0.3f
private const val NEAR_SCALE = 28f / 36f
private const val MAX_LINES = 3
private const val INSTRUMENTAL = "• • •"
private val lineGap = 14.dp

/* Large lyrics for now playing. Synced lyrics keep the current line at the vertical centre; plain lyrics
   move through the space as the track plays. `controlsTop` is the top of the side buttons in the root's
   pixels while they show: the lyrics then keep to the space above them, so no line sits under a button or
   its label, and hide while not even the current line fits there.

   What it costs: the position is read four times a second by an effect that writes the current line only
   when it changes, so a tick recomposes nothing and draws nothing. A line recomposes only when its own look
   changes (about four lines per line change). Each line is measured once, at the current line's size, and
   shrinks by its layer's scale, so a change of look never lays text out again; the column moves by its
   layer's translation, one eased move per line change. No layer is drawn offscreen: alpha is applied to
   each line's drawing, and there is no fade at the edges, only whole lines. */
@Composable
fun LyricsPane(
    lyrics: Lyrics,
    position: () -> Double,
    duration: Int?,
    controlsTop: () -> Float?,
    modifier: Modifier = Modifier,
) {
    when (lyrics) {
        is Lyrics.Synced -> key(lyrics) {
            PaneLines(lyrics.lines.map { it.text.ifBlank { INSTRUMENTAL } }, timed = lyrics.lines, duration, position, controlsTop, modifier)
        }
        is Lyrics.Plain -> key(lyrics) {
            PaneLines(lyrics.text.lines().map { it.trim() }, timed = null, duration, position, controlsTop, modifier)
        }
        Lyrics.None -> Box(modifier)
    }
}

@Stable
private class PaneState {
    var current by mutableIntStateOf(NO_LINE)
    var progress by mutableFloatStateOf(0f)
    var slots by mutableStateOf<Slots?>(null)
    var window by mutableStateOf(IntRange.EMPTY)
    var height by mutableIntStateOf(0)
    var top by mutableFloatStateOf(0f)
    val offset = Animatable(0f)

    fun target(timed: Boolean, controlsTop: Float?, controlsGap: Int): Pair<Slots, PaneTarget>? {
        val slots = slots ?: return null
        if (height == 0) return null
        val bottom = controlsTop?.let { min(height, (it - top).roundToInt() - controlsGap) } ?: height
        return slots to if (timed) syncedTarget(slots, current, 0, bottom, NEAR_SCALE) else plainTarget(slots, progress, 0, bottom)
    }
}

@Composable
private fun PaneLines(
    lines: List<String>,
    timed: List<LyricLine>?,
    duration: Int?,
    position: () -> Double,
    controlsTop: () -> Float?,
    modifier: Modifier,
) {
    val state = remember { PaneState() }
    val motion = LocalEffects.current.motion
    val density = LocalDensity.current
    val gap = with(density) { lineGap.roundToPx() }
    val controlsGap = with(density) { CasaSpace.medium.roundToPx() }
    val nearAlpha = lyricNearAlpha()
    FollowPosition(state, timed, duration, position)
    LaunchedEffect(state, motion) {
        var placed: Slots? = null
        snapshotFlow { state.target(timed != null, controlsTop(), controlsGap) }.filterNotNull().collectLatest { (slots, target) ->
            state.window = target.window
            if (motion && slots == placed) {
                state.offset.animateTo(target.offset.toFloat(), tween(MOVE_MILLIS, easing = FastOutSlowInEasing))
            } else {
                placed = slots
                state.offset.snapTo(target.offset.toFloat())
            }
        }
    }
    Box(
        modifier = modifier.onPlaced { coordinates ->
            state.height = coordinates.size.height
            state.top = coordinates.positionInRoot().y
        },
    ) {
        Layout(
            content = {
                lines.forEachIndexed { index, text ->
                    val look = remember(index) {
                        derivedStateOf { if (timed != null) lineLook(index, state.current, state.window) else plainLook(index, state.window) }
                    }
                    PaneLine(text, look, nearAlpha, motion)
                }
            },
            modifier = Modifier
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .graphicsLayer { translationY = state.offset.value },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val placeables = measurables.map { it.measure(Constraints(maxWidth = width)) }
            val tops = IntArray(placeables.size)
            placeables.indices.drop(1).forEach { tops[it] = tops[it - 1] + placeables[it - 1].height + gap }
            val slots = Slots(tops, IntArray(placeables.size) { placeables[it].height }, gap)
            if (slots != Snapshot.withoutReadObservation { state.slots }) state.slots = slots
            layout(width, slots.bottom) { placeables.forEachIndexed { i, line -> line.place(0, tops[i]) } }
        }
    }
}

/* The only reader of the position: it writes the current line (or, for plain lyrics, the progress) four
   times a second, and a write that changes nothing invalidates nothing. */
@Composable
private fun FollowPosition(state: PaneState, timed: List<LyricLine>?, duration: Int?, position: () -> Double) {
    val read by rememberUpdatedState(position)
    LaunchedEffect(state, timed, duration) {
        while (true) {
            val now = read()
            if (timed != null) state.current = currentLineIndex(timed, (now * 1000).toLong()) else state.progress = trackFraction(now, duration)
            delay(TICK_MILLIS)
        }
    }
}

/* Recomposes only when its look changes; the change then eases the layer's alpha and scale. */
@Composable
private fun PaneLine(text: String, look: State<LineLook>, nearAlpha: Float, motion: Boolean) {
    val target = look.value
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(scaleOf(target)) }
    LaunchedEffect(target, nearAlpha, motion) {
        val wantedAlpha = alphaOf(target, nearAlpha)
        if (motion) {
            launch { alpha.animateTo(wantedAlpha, tween(MOVE_MILLIS)) }
            scale.animateTo(scaleOf(target), tween(MOVE_MILLIS, easing = FastOutSlowInEasing))
        } else {
            alpha.snapTo(wantedAlpha)
            scale.snapTo(scaleOf(target))
        }
    }
    Text(
        text = text,
        style = CasaType.lyric,
        color = CasaTheme.colors.text,
        maxLines = MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha.value
            scaleX = scale.value
            scaleY = scale.value
            transformOrigin = TransformOrigin(0f, 0.5f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    )
}

private fun alphaOf(look: LineLook, nearAlpha: Float) = when (look) {
    LineLook.Current -> 1f
    LineLook.Near -> nearAlpha
    LineLook.Far -> FAR_ALPHA
    LineLook.Hidden -> 0f
}

private fun scaleOf(look: LineLook) = if (look == LineLook.Current) 1f else NEAR_SCALE

private val previewSynced = Lyrics.Synced(
    listOf(
        "Streetlights hum a quiet tune",
        "Paper moons above the wires",
        "We drift along the avenue",
        "",
        "Counting down the city's fires and every window burning gold above the river as the last train leaves",
        "Hold the night a little longer",
        "Before the morning finds us",
    ).mapIndexed { i, text -> LyricLine(timeMs = 10_000L + i * 4_000L, text = text) },
)

@Composable
private fun LyricsPanePreview(lyrics: Lyrics, seconds: Double) = CasaThemePreview {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop(dim = NOW_PLAYING_DIM, drifting = false)
        LyricsPane(
            lyrics = lyrics,
            position = { seconds },
            duration = 60,
            controlsTop = { null },
            modifier = Modifier.align(Alignment.CenterEnd).width(360.dp).fillMaxSize().padding(vertical = CasaSpace.edgeVertical),
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LyricsSyncedPreview() = LyricsPanePreview(previewSynced, seconds = 20.0)

@Preview(device = "id:tv_1080p")
@Composable
private fun LyricsBeforeFirstLinePreview() = LyricsPanePreview(previewSynced, seconds = 2.0)

@Preview(device = "id:tv_1080p")
@Composable
private fun LyricsPlainPreview() = LyricsPanePreview(
    Lyrics.Plain(previewSynced.lines.joinToString("\n") { it.text } + "\n\n" + previewSynced.lines.joinToString("\n") { it.text }),
    seconds = 20.0,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun LyricsNonePreview() = LyricsPanePreview(Lyrics.None, seconds = 20.0)
