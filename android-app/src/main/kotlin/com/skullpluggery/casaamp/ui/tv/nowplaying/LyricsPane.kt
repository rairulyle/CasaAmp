package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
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
import com.skullpluggery.casaamp.core.lyrics.lineSeekSeconds
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val TICK_MILLIS = 250L
private const val MOVE_MILLIS = 300
private const val LINE_REPEAT_MILLIS = 120L
internal const val LYRICS_USE_MILLIS = 5_000L
private const val FAR_ALPHA = 0.3f
private const val MAX_LINES = 4
private const val INSTRUMENTAL = "• • •"

/* Where the lyrics stand relative to the controls: beside the side buttons (cover), where they show (vinyl), or above them
   where a finger has room for both. */
enum class LyricsArrangement(val alphaWithControls: Float) { BesideControls(0.5f), UnderControls(0f), AboveControls(1f) }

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
    controlsShown: State<Boolean>,
    arrangement: LyricsArrangement,
    modifier: Modifier = Modifier,
    shiftMs: Int = 0,
    use: LyricsUse = remember { LyricsUse() },
    focusable: Boolean = false,
    onSeek: ((seconds: Int) -> Unit)? = null,
    topTaken: Dp = 0.dp,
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
        key(lyrics) { PaneLines(text, duration, position, controlsShown, arrangement, shiftMs, use, focusable, onSeek, topTaken, modifier) }
    }
}

@Stable
internal class PaneState(initialAlpha: Float) {
    var current by mutableIntStateOf(NO_LINE)
    var progress by mutableFloatStateOf(0f)
    var slots by mutableStateOf<Slots?>(null)
    var window by mutableStateOf(IntRange.EMPTY)
    var height by mutableIntStateOf(0)
    var topTaken by mutableIntStateOf(0)

    /* The line a listener moved to or asked for, which holds the lyrics until they follow the song again. */
    var chosen by mutableStateOf<Int?>(null)
        private set
    private var sought by mutableStateOf(false)
    val centre: Int get() = chosen ?: current
    val offset = Animatable(0f)
    val alpha = Animatable(initialAlpha)

    fun choose(line: Int, seeks: Boolean) {
        chosen = line
        sought = seeks
    }

    fun follow() {
        chosen = null
        sought = false
    }

    fun leave() {
        if (!sought) follow()
    }

    /* A line sought holds until the song is there: the player answers late, and starts up to a second before it. */
    suspend fun followAgain() = snapshotFlow { chosen to sought }.collectLatest { (line, asked) ->
        if (line == null) return@collectLatest
        withTimeoutOrNull(LYRICS_USE_MILLIS) { if (asked) snapshotFlow { current }.first { it == line } else awaitCancellation() }
        follow()
    }

    fun target(timed: Boolean, nearScale: Float): Pair<Slots, PaneTarget>? {
        val slots = slots ?: return null
        if (height == 0) return null
        return slots to if (timed) syncedTarget(slots, centre, 0, height, nearScale, topTaken) else plainTarget(slots, progress, 0, height)
    }
}

@Composable
private fun PaneLines(
    text: PaneText,
    duration: Int?,
    position: () -> Double,
    controlsShown: State<Boolean>,
    arrangement: LyricsArrangement,
    shiftMs: Int,
    use: LyricsUse,
    focusable: Boolean,
    onSeek: ((seconds: Int) -> Unit)?,
    topTaken: Dp,
    modifier: Modifier,
) {
    val sizes = if (arrangement == LyricsArrangement.BesideControls) besideSizes else underSizes
    val state = remember { PaneState(Snapshot.withoutReadObservation { lyricsAlpha(arrangement, controlsShown.value, use.focused) }) }
    val motion = LocalEffects.current.motion
    val density = LocalDensity.current
    val gap = with(density) { sizes.gap.roundToPx() }
    val taken = with(density) { topTaken.roundToPx() }
    SideEffect { state.topTaken = taken }
    val nearAlpha = lyricNearAlpha()
    val timed = text.timed
    FollowPosition(state, timed, shiftMs, duration, position)
    LaunchedEffect(state) { state.followAgain() }
    val shift by rememberUpdatedState(shiftMs)
    val seek by rememberUpdatedState(onSeek)
    val seekTo = remember(state, timed, duration) {
        { line: Int ->
            if (timed != null && duration != null) seek?.let { go ->
                state.choose(line, seeks = true)
                go(lineSeekSeconds(timed, line, shift, duration))
            }
        }
    }
    val seen by remember(arrangement) { derivedStateOf { lyricsAlpha(arrangement, controlsShown.value, use.focused) > 0f } }
    val tap = seekTo.takeIf { timed != null && onSeek != null && !LocalWindowLayout.current.television && seen }
    LaunchedEffect(state, motion) {
        var placed: Slots? = null
        snapshotFlow { state.target(timed != null, sizes.nearScale) }.filterNotNull().collectLatest { (slots, target) ->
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
        snapshotFlow { lyricsAlpha(arrangement, controlsShown.value, use.focused) }.collectLatest { wanted ->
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
            .onSizeChanged { state.height = it.height }
            .then(if (timed == null) Modifier else Modifier.linesByKeys(state, timed.size, use, focusable, canSeek = onSeek != null, seekTo)),
    ) {
        Layout(
            content = {
                text.lines.forEachIndexed { index, line ->
                    val look = remember(index) {
                        derivedStateOf { if (timed != null) lineLook(index, state.centre, state.window) else plainLook(index, state.window) }
                    }
                    val origin = remember(index) { derivedStateOf { lineOrigin(index, state.centre) } }
                    PaneLine(line, look, origin, sizes, nearAlpha, motion, onTap = tap?.let { { it(index) } })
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

@Composable
private fun Modifier.linesByKeys(state: PaneState, count: Int, use: LyricsUse, focusable: Boolean, canSeek: Boolean, seekTo: (Int) -> Unit): Modifier {
    val throttle = rememberKeyThrottle(LINE_REPEAT_MILLIS)
    val takesFocus = focusable && !byTouch()
    return this
        .onFocusChanged { if (!it.isFocused) state.leave() }
        .focusRequester(use.lines)
        .focusProperties { canFocus = takesFocus }
        .onKeyEvent { event ->
            val action = lyricsKeyOf(event.key, canSeek) ?: return@onKeyEvent false
            val pressed = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
            when (action) {
                LyricsKey.PreviousLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = -1, count), seeks = false)
                LyricsKey.NextLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = 1, count), seeks = false)
                LyricsKey.Seek -> if (pressed) seekTo(state.centre.coerceAtLeast(0))
                LyricsKey.Timing -> if (pressed) use.timing.tryRequestFocus()
            }
            true
        }
        .focusable()
}

/* The only reader of the position: it writes the current line (or, for plain lyrics, the progress) four
   times a second, and a write that changes nothing invalidates nothing. */
@Composable
private fun FollowPosition(state: PaneState, timed: List<LyricLine>?, shiftMs: Int, duration: Int?, position: () -> Double) {
    val read by rememberUpdatedState(position)
    LaunchedEffect(state, timed, shiftMs, duration) {
        while (true) {
            val now = read()
            if (timed != null) state.current = currentLineIndex(timed, (now * 1000).toLong(), shiftMs) else state.progress = trackFraction(now, duration)
            delay(TICK_MILLIS)
        }
    }
}

/* Recomposes only when its look changes. The size changes at once: easing it would rasterise the glyphs
   again at every step. Only the alpha eases. */
@Composable
private fun PaneLine(text: String, look: State<LineLook>, origin: State<Float>, sizes: LyricSizes, nearAlpha: Float, motion: Boolean, onTap: (() -> Unit)?) {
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
        modifier = Modifier
            .graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, originY)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .then(if (onTap == null || target == LineLook.Hidden) Modifier else Modifier.tapped(onTap)),
    )
}

@Composable
private fun Modifier.tapped(onTap: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures { tap() } }.semantics {
        onClick {
            tap()
            true
        }
    }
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
private fun LyricsPanePreview(lyrics: Lyrics, seconds: Double) = CasaThemePreview(Themes.dynamic) {
    val controlsShown = remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop()
        LyricsPane(
            lyrics = lyrics,
            position = { seconds },
            duration = 60,
            controlsShown = controlsShown,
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
