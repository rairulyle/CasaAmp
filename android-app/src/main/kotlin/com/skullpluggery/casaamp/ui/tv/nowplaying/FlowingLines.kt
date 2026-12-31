package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.lyrics.LineLook
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.LyricsStyle
import com.skullpluggery.casaamp.core.lyrics.lineStand
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
import com.skullpluggery.casaamp.core.lyrics.style
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaColors
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.theme.LocalFocusShows
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val PAGE_LINE_SIZE = 32f
private const val LEAST_LINE_SIZE = 22f

/* About as many of the font's sizes as a line of a song is wide. */
private const val LINE_EMS = 15f
private const val LEAST_LINE_EMS = 12f

/* A page that high has room, under what is kept over the current line, for it and the next with two rows each. */
private const val PAGE_EMS_HIGH = 9f
private val usualCurrentScale = LyricsLook.CLASSIC.style.current.scale

/* The size of the lines and all that goes with it. */
@Immutable
internal class LinesType(val size: Float) {
    val style = CasaType.lyric.copy(fontSize = size.sp, lineHeight = (size * 1.25f).sp, lineBreak = LineBreak.Heading)
    val space = (size * 0.44f).dp
    val dot = (size * 0.375f).dp
}

internal val usualPageLines = LinesType(PAGE_LINE_SIZE)

internal fun pageLines(width: Dp, high: Dp, larger: Float): LinesType = usualPageLines.largerIn(minOf(width / LEAST_LINE_EMS, high / PAGE_EMS_HIGH), larger)

/* Smaller than the page's where a column has not its width. */
internal fun linesTypeIn(width: Dp, larger: Float = 1f): LinesType = LinesType((width.value / LINE_EMS).coerceIn(LEAST_LINE_SIZE, PAGE_LINE_SIZE)).largerIn(width / LEAST_LINE_EMS, larger)

/* As much larger as there is room for the `most`, but no less than the usual current line is. */
private fun LinesType.largerIn(most: Dp, larger: Float): LinesType =
    if (larger == 1f) this else LinesType(size * (most.value / size).coerceIn(usualCurrentScale, larger))

/* Over the current line in the player's column there is room for one passed line of two rows, or where few fit none: they are
   for what comes. */
internal fun restIn(high: Dp, row: Dp, space: Dp): Dp = if (high >= (row + space * 2) * ROWS_WITH_PASSED) row * 2 + space * 2 else 0.dp

private const val ROWS_WITH_PASSED = 8

/* How large the card of one line draws it, and the page its current line. */
internal const val CARD_LINE_SIZE = 17f
internal val usualCurrentLine = PAGE_LINE_SIZE * usualCurrentScale

private val plainStyle = CasaType.rowTitle.copy(fontSize = 22.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
private val lineCorner = 16.dp

/* Room at the start of the words for a blurred line, which its layer would cut there. */
internal val blurRoom = 12.dp

/* The rest of a line's width is what the current one grows into. */
private const val LINE_WIDTH = 0.93f

/* The current line rests under room for one of two rows, or in a low window for one. */
private val restLeast = 108.dp

/* A line fades as a whole, never through its letters: past the top from here on, and gone where the top would cut into them;
   towards the bottom from `GOES_BELOW` of the room on. */
private val goesFrom = 16.dp
private val goneAt = (-8).dp
private const val GOES_BELOW = 0.62f
private const val PLAIN_GOES_BELOW = 0.88f
private const val PLAIN_TOP = 0.05f
private const val FAR_JUMP = 8
private const val STAGING = 4

/* How much of a line shows whose rows are from `top` to `bottom` in a `room` that high, and which fades below that part of it. */
internal fun lineShows(top: Dp, bottom: Dp, room: Dp, below: Float = GOES_BELOW): Float =
    minOf((top - goneAt) / (goesFrom - goneAt), (room - bottom) / (room * (1 - below))).coerceIn(0f, 1f)

/* The line that stands for the lyrics where only one of them is shown: the first one through a short intro. */
@Composable
internal fun rememberLineOnCard(lyrics: Lyrics.Synced, shiftMs: Int, now: State<Double>): State<Int> = remember(lyrics, shiftMs, now) {
    derivedStateOf {
        when (val brief = lyricsBriefAt(lyrics, (now.value * 1_000).toLong(), shiftMs)) {
            is LyricsBrief.Line -> brief.index
            is LyricsBrief.Break -> brief.index
            else -> NO_LINE
        }
    }
}

/* The lines of the lyrics as they go with the song, on their page and in the player's column. `room` is how high they show,
   where that is less than they are laid out for, and `rest` is over the current line. `line` is what the place they are in
   adds to each. */
@Composable
internal fun FlowingLines(
    lines: List<LyricLine>,
    state: LinesState,
    list: LazyListState,
    type: LinesType,
    look: NowPlayingLook,
    style: LyricsStyle,
    now: State<Double>,
    shiftMs: Int,
    modifier: Modifier = Modifier,
    reading: Boolean = false,
    follows: Boolean = true,
    scrolls: Boolean = true,
    ring: Boolean = false,
    rest: Dp? = null,
    room: (() -> Dp)? = null,
    onTap: ((Int) -> Unit)? = null,
    line: (Int) -> Modifier,
) {
    val motion = LocalEffects.current.motion
    val density = LocalDensity.current
    val nearAlpha = lyricNearAlpha(
        onCover = when (look) {
            NowPlayingLook.COVER -> true
            NowPlayingLook.VINYL -> false
        },
    )
    val drawn = if (motion) style else style.still
    val moves = remember(lines, drawn) { LineMoves(lines, drawn, at = state.centre.coerceAtLeast(0)) }
    if (drawn.rowDelayMs > 0) LaunchedEffect(moves) { moves.trail.run() }
    /* With a single line under the current one there is no end of a list to fade towards. */
    val below = if (style.hidesLines) PLAIN_GOES_BELOW else GOES_BELOW
    LaunchedEffect(state, moves, follows, motion) {
        if (follows) snapshotFlow { state.centre.coerceAtLeast(0) }.collectLatest { list.moveOnTo(it, motion, trail = moves.goTo(it, bySong = state.current == it)) }
    }
    BoxWithConstraints(modifier = modifier) {
        LazyColumn(
            state = list,
            userScrollEnabled = scrolls,
            contentPadding = PaddingValues(top = rest ?: (maxHeight * style.rest).coerceAtLeast(minOf(restLeast, maxHeight / 4)), bottom = maxHeight * style.roomBelow),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, words ->
                val lineLook = remember(state, drawn, index, reading) {
                    derivedStateOf { drawn.look(lineStand(index, state.centre), reading = reading || drawn.hidesLines && state.looksAround) }
                }
                FlowingLine(
                    line = words,
                    type = type,
                    look = lineLook,
                    nearAlpha = nearAlpha,
                    moves = moves,
                    index = index,
                    motion = motion,
                    shows = { lag -> if (index == state.centre) 1f else list.shows(index, type.space, room?.invoke(), density, below, lag) },
                    focused = ring && LocalFocusShows.current && index == state.centre.coerceAtLeast(0),
                    onTap = onTap?.let { { it(index) } },
                    passed = { breakPassed(LyricsBrief.Break(index, words.timeMs + shiftMs, lines.getOrNull(index + 1)?.let { it.timeMs + shiftMs }), now.value) },
                    modifier = line(index),
                )
            }
        }
    }
}

/* Lyrics without times: they stand still, and none of them is the current one. */
@Composable
internal fun PlainLines(text: String, list: LazyListState, modifier: Modifier, scrolls: Boolean = true, room: (() -> Dp)? = null, line: (Int) -> Modifier) {
    val density = LocalDensity.current
    val lines = remember(text) { text.lines().map { it.trim() } }
    BoxWithConstraints(modifier = modifier) {
        LazyColumn(
            state = list,
            userScrollEnabled = scrolls,
            contentPadding = PaddingValues(top = maxHeight * PLAIN_TOP, bottom = maxHeight * (1 - PLAIN_GOES_BELOW)),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, words ->
                val ends = Modifier.graphicsLayer {
                    alpha = list.shows(index, space = 0.dp, room?.invoke(), density, PLAIN_GOES_BELOW)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                Text(text = words, style = plainStyle, color = CasaTheme.colors.text, modifier = line(index).then(ends).fillMaxWidth())
            }
        }
    }
}

private fun LazyListState.shows(line: Int, space: Dp, room: Dp?, density: Density, below: Float, lag: Float = 0f): Float = with(density) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == line } ?: return 1f
    val top = item.offset - layoutInfo.viewportStartOffset + lag
    lineShows(top.toDp() + space, (top + item.size).toDp() - space, room ?: layoutInfo.viewportSize.height.toDp(), below)
}

/* How the lines go from one to the next in their style. */
@Stable
private class LineMoves(private val lines: List<LyricLine>, val style: LyricsStyle, private var at: Int) {
    val trail = RowTrail(style.longestDelayMs)
    var wentOnTo by mutableIntStateOf(NO_LINE)
        private set

    /* The trail, where the rows are to follow. */
    fun goTo(line: Int, bySong: Boolean): RowTrail? {
        val goesOn = bySong && style.movesOn(lines, at, line)
        at = line
        wentOnTo = if (goesOn) line else NO_LINE
        return trail.takeIf { goesOn && style.rowDelayMs > 0 }?.also { it.start(line) }
    }

    fun lag(index: Int): Float = if (style.rowDelayMs == 0) 0f else trail.lag(style.rowDelay(index, trail.lead))
}

private suspend fun LazyListState.moveOnTo(line: Int, motion: Boolean, trail: RowTrail?) {
    snapshotFlow { layoutInfo.viewportSize.height }.first { it > 0 }
    if (!motion) return scrollToItem(line)
    val seen = layoutInfo.visibleItemsInfo.firstOrNull { it.index == line }
    if (seen == null) {
        if (abs(line - firstVisibleItemIndex) > FAR_JUMP) scrollToItem((line + if (line > firstVisibleItemIndex) -STAGING else STAGING).coerceAtLeast(0))
        animateScrollToItem(line)
        return
    }
    scroll {
        var gone = 0f
        animate(0f, seen.offset.toFloat(), animationSpec = CasaMotion.linesMoveOn) { value, _ ->
            val by = scrollBy(value - gone)
            gone += by
            trail?.moved(by)
        }
    }
}

@Composable
private fun FlowingLine(line: LyricLine, type: LinesType, look: State<LineLook>, nearAlpha: Float, moves: LineMoves, index: Int, motion: Boolean, shows: (lag: Float) -> Float, focused: Boolean, onTap: (() -> Unit)?, passed: () -> Float, modifier: Modifier) {
    val target = look.value
    val ring = if (focused) Modifier.lineFocus(CasaTheme.colors, type.space, moves.style.current.scale) else Modifier
    /* A television's graphics chip has no time left for blur, nor for drawing the letters anew at every size between two. */
    val slow = LocalWindowLayout.current.television
    val spec = if (motion) CasaMotion.lineLights else snap()
    val alpha = animateFloatAsState(target.alpha ?: nearAlpha, spec, label = "lineAlpha")
    val scale = animateFloatAsState(target.scale, if (slow) snap() else spec, label = "lineScale")
    val blur = animateFloatAsState(if (slow) 0f else target.blur, spec, label = "lineBlur")
    val hop = rememberHop(moves, index, sung = line.text.isNotBlank())
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onTap == null || target.alpha == 0f) Modifier else Modifier.pressed(onTap))
            .graphicsLayer {
                val lag = moves.lag(index)
                translationY = lag + hop.value
                this.alpha = alpha.value * shows(lag)
                scaleX = scale.value
                scaleY = scale.value
                transformOrigin = TransformOrigin(blurRoom.toPx() / size.width, 0.5f)
                val radius = blur.value.roundToInt().toFloat()
                renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
                /* Letters do not overlap, so only a blurred line needs a picture of its own. */
                compositingStrategy = if (radius > 0f) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
            }
            .padding(start = blurRoom, top = type.space, bottom = type.space),
    ) {
        if (line.text.isBlank()) {
            BreakDots(type.dot, Modifier.padding(vertical = type.space).then(ring), passed = if (target.alpha == 1f) passed else { { 0f } })
        } else {
            Text(text = line.text, style = type.style, color = CasaTheme.colors.text, modifier = Modifier.fillMaxWidth(LINE_WIDTH).wrapContentWidth(Alignment.Start).then(ring).brokenAtFullWidth())
        }
    }
}

/* How far up from its place a line is, once the song has gone on to it in a style whose lines hop. */
@Composable
private fun rememberHop(moves: LineMoves, index: Int, sung: Boolean): State<Float> {
    val hop = remember(moves) { Animatable(0f) }
    val height = with(LocalDensity.current) { moves.style.hop.dp.toPx() }
    if (height > 0f && sung) LaunchedEffect(hop, index) {
        snapshotFlow { moves.wentOnTo == index }.drop(1).collect { if (it) hop.animateTo(0f, CasaMotion.lineHops, initialVelocity = -height * CasaMotion.LINE_HOP_SPEED) }
    }
    return hop.asState()
}

/* As wide as its words are in one row, but laid out in all the width: in no more than that they break at some sizes of the
   letters, as the breaker takes them for a little wider. */
private fun Modifier.brokenAtFullWidth(): Modifier = layout { words, room ->
    val wide = words.maxIntrinsicWidth(room.maxHeight)
    val rows = words.measure(room.copy(minWidth = room.maxWidth))
    layout(minOf(wide, rows.width), rows.height) { rows.placeRelative(0, 0) }
}

/* The focus of a line that has no surface of its own. */
private fun Modifier.lineFocus(colors: CasaColors, space: Dp, scale: Float): Modifier = drawBehind {
    val (across, down) = blurRoom.toPx() / scale to space.toPx() * 0.6f
    val stroke = CasaSpace.focusRingWidth.toPx()
    val topLeft = Offset(stroke / 2 - across, -down)
    val ring = Size(size.width + (across - stroke / 2) * 2, size.height + down * 2)
    val corner = CornerRadius(lineCorner.toPx())
    drawRoundRect(colors.fillFocused, topLeft, ring, corner)
    drawRoundRect(colors.focus, topLeft, ring, corner, style = Stroke(stroke))
}
