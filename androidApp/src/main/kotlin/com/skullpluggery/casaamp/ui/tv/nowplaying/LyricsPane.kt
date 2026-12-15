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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.roundToInt

private const val TICK_MILLIS = 250L
private const val MOVE_MILLIS = 300
private const val FAR_ALPHA = 0.3f
private const val MAX_LINES = 3
private const val INSTRUMENTAL = "• • •"

/* Where the lyrics stand relative to the side buttons. Beside them (cover) the lyrics keep to the space above
   the buttons while they show; under them (vinyl, where the buttons fill the lyrics' space) they hide. */
enum class LyricsArrangement(val hidesWithControls: Boolean) { BesideControls(false), UnderControls(true) }

/* The side buttons as the lyrics see them: whether they show, and their top in the root's pixels. */
@Stable
class LyricsControls(val shown: State<Boolean>, val top: State<Float?>)

/* One text style per arrangement, and the scale of every line but the current one. */
@Immutable
private class LyricSizes(val style: TextStyle, val nearScale: Float, val gap: Dp)

private val besideSizes = LyricSizes(CasaType.lyric, nearScale = 28f / 36f, gap = 14.dp)
private val underSizes = LyricSizes(CasaType.lyricCompact, nearScale = 24f / 30f, gap = 10.dp)

/* The lines of the lyrics; synced lyrics also carry their times. */
@Immutable
private class PaneText(val lines: List<String>, val timed: List<LyricLine>?)

/* Large lyrics for now playing. Synced lyrics keep the current line at the vertical centre; plain lyrics
   move through the space as the track plays. Nothing here is blurred or drawn offscreen: the TV's graphics
   chip has no time left for either on now playing. */
@Composable
fun LyricsPane(
    lyrics: Lyrics,
    position: () -> Double,
    duration: Int?,
    controls: LyricsControls,
    arrangement: LyricsArrangement,
    modifier: Modifier = Modifier,
) {
    val text = remember(lyrics) {
        when (lyrics) {
            is Lyrics.Synced -> PaneText(lyrics.lines.map { it.text.ifBlank { INSTRUMENTAL } }, lyrics.lines)
            is Lyrics.Plain -> PaneText(lyrics.text.lines().map { it.trim() }, null)
            Lyrics.None -> null
        }
    }
    if (text == null) {
        Box(modifier)
    } else {
        key(lyrics) { PaneLines(text, duration, position, controls, arrangement, modifier) }
    }
}

@Stable
private class PaneState(shown: Boolean) {
    var current by mutableIntStateOf(NO_LINE)
    var progress by mutableFloatStateOf(0f)
    var slots by mutableStateOf<Slots?>(null)
    var window by mutableStateOf(IntRange.EMPTY)
    var height by mutableIntStateOf(0)
    var top by mutableFloatStateOf(0f)
    val offset = Animatable(0f)
    val alpha = Animatable(if (shown) 1f else 0f)

    fun target(timed: Boolean, nearScale: Float, controlsTop: Float?, controlsGap: Int): Pair<Slots, PaneTarget>? {
        val slots = slots ?: return null
        if (height == 0) return null
        val bottom = spaceBottom(height, controlsTop?.let { (it - top).roundToInt() - controlsGap })
        return slots to if (timed) syncedTarget(slots, current, 0, bottom, nearScale) else plainTarget(slots, progress, 0, bottom)
    }
}

@Composable
private fun PaneLines(
    text: PaneText,
    duration: Int?,
    position: () -> Double,
    controls: LyricsControls,
    arrangement: LyricsArrangement,
    modifier: Modifier,
) {
    val sizes = if (arrangement == LyricsArrangement.UnderControls) underSizes else besideSizes
    val state = remember { PaneState(lyricsShown(arrangement.hidesWithControls, Snapshot.withoutReadObservation { controls.shown.value })) }
    val motion = LocalEffects.current.motion
    val density = LocalDensity.current
    val gap = with(density) { sizes.gap.roundToPx() }
    val controlsGap = with(density) { CasaSpace.medium.roundToPx() }
    val nearAlpha = lyricNearAlpha()
    val timed = text.timed
    FollowPosition(state, timed, duration, position)
    LaunchedEffect(state, motion, arrangement) {
        var placed: Slots? = null
        snapshotFlow {
            val top = controls.top.value.takeIf { controls.shown.value && !arrangement.hidesWithControls }
            state.target(timed != null, sizes.nearScale, top, controlsGap)
        }.filterNotNull().collectLatest { (slots, target) ->
            state.window = target.window
            if (motion && slots == placed) {
                state.offset.animateTo(target.offset.toFloat(), tween(MOVE_MILLIS, easing = FastOutSlowInEasing))
            } else {
                placed = slots
                state.offset.snapTo(target.offset.toFloat())
            }
        }
    }
    LaunchedEffect(state, motion, arrangement) {
        snapshotFlow { lyricsShown(arrangement.hidesWithControls, controls.shown.value) }.collectLatest { shown ->
            val wanted = if (shown) 1f else 0f
            if (motion) state.alpha.animateTo(wanted, tween(MOVE_MILLIS)) else state.alpha.snapTo(wanted)
        }
    }
    val measure = remember(state, gap) {
        MeasurePolicy { measurables, constraints ->
            val width = constraints.maxWidth
            val placeables = measurables.map { it.measure(Constraints(maxWidth = width)) }
            val tops = IntArray(placeables.size)
            placeables.indices.drop(1).forEach { tops[it] = tops[it - 1] + placeables[it - 1].height + gap }
            val slots = Slots(tops, IntArray(placeables.size) { placeables[it].height }, gap)
            if (slots != Snapshot.withoutReadObservation { state.slots }) state.slots = slots
            layout(width, slots.bottom) { placeables.forEachIndexed { i, line -> line.place(0, tops[i]) } }
        }
    }
    Box(
        modifier = modifier
            .clipToBounds()
            .onPlaced { coordinates ->
                state.height = coordinates.size.height
                state.top = coordinates.positionInRoot().y
            },
    ) {
        Layout(
            content = {
                text.lines.forEachIndexed { index, line ->
                    val look = remember(index) {
                        derivedStateOf { if (timed != null) lineLook(index, state.current, state.window) else plainLook(index, state.window) }
                    }
                    val origin = remember(index) { derivedStateOf { lineOrigin(index, state.current) } }
                    PaneLine(line, look, origin, sizes, nearAlpha, motion)
                }
            },
            modifier = Modifier
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .graphicsLayer {
                    translationY = state.offset.value
                    alpha = state.alpha.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            measurePolicy = measure,
        )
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

/* Recomposes only when its look changes. The size changes at once: easing it would rasterise the glyphs
   again at every step. Only the alpha eases. */
@Composable
private fun PaneLine(text: String, look: State<LineLook>, origin: State<Float>, sizes: LyricSizes, nearAlpha: Float, motion: Boolean) {
    val target = look.value
    val scale = if (target == LineLook.Current) 1f else sizes.nearScale
    val originY = origin.value
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(target, nearAlpha, motion) {
        val wantedAlpha = alphaOf(target, nearAlpha)
        if (motion) alpha.animateTo(wantedAlpha, tween(MOVE_MILLIS)) else alpha.snapTo(wantedAlpha)
    }
    Text(
        text = text,
        style = sizes.style,
        color = CasaTheme.colors.text,
        maxLines = MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha.value
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, originY)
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
private fun LyricsPanePreview(lyrics: Lyrics, seconds: Double) = CasaThemePreview(Themes.glass) {
    val controls = remember { LyricsControls(mutableStateOf(false), mutableStateOf(null)) }
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop(browsing = false)
        LyricsPane(
            lyrics = lyrics,
            position = { seconds },
            duration = 60,
            controls = controls,
            arrangement = LyricsArrangement.BesideControls,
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
