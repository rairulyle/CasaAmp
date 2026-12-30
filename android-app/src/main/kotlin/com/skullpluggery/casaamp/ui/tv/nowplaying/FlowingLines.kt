package com.skullpluggery.casaamp.ui.tv.nowplaying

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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val PAGE_LINE_SIZE = 32f
private const val LEAST_LINE_SIZE = 22f
private const val CURRENT_SCALE = 1.06f

/* About as many of the font's sizes as a line of a song is wide. */
private const val LINE_EMS = 15f

/* The size of the lines and all that goes with it. */
@Immutable
internal class LinesType(val size: Float) {
    val style = CasaType.lyric.copy(fontSize = size.sp, lineHeight = (size * 1.25f).sp, lineBreak = LineBreak.Heading)
    val space = (size * 0.44f).dp
    val dot = (size * 0.375f).dp

    /* How much smaller a line of this size, the current one, is than on the page. */
    val toPage: Float get() = size / PAGE_LINE_SIZE
}

internal val pageLines = LinesType(PAGE_LINE_SIZE)

/* Smaller than the page's where a column has not its width. */
internal fun linesTypeIn(width: Dp): LinesType = LinesType((width.value / LINE_EMS).coerceIn(LEAST_LINE_SIZE, PAGE_LINE_SIZE))

/* Over the current line in the player's column there is room for one passed line of two rows, or where few fit none: they are
   for what comes. */
internal fun restIn(high: Dp, row: Dp, space: Dp): Dp = if (high >= (row + space * 2) * ROWS_WITH_PASSED) row * 2 + space * 2 else 0.dp

private const val ROWS_WITH_PASSED = 8

/* How much smaller the card of one line draws it than the page does. */
internal const val CARD_TO_PAGE = 17f / (PAGE_LINE_SIZE * CURRENT_SCALE)

private val plainStyle = CasaType.rowTitle.copy(fontSize = 22.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
private val lineCorner = 16.dp

/* Room at the start of the words for a blurred line, which its layer would cut there. */
internal val blurRoom = 12.dp

/* The rest of a line's width is what the current one grows into. */
private const val LINE_WIDTH = 0.93f

/* The current line rests under room for one of two rows, or in a low window for one. */
private const val REST_FRACTION = 0.055f
private val restLeast = 108.dp
private const val ROOM_BELOW_LAST = 0.55f

/* A line fades as a whole, never through its letters: past the top from here on, and gone where the top would cut into them;
   towards the bottom from `GOES_BELOW` of the room on. */
private val goesFrom = 16.dp
private val goneAt = (-8).dp
private const val GOES_BELOW = 0.62f
private const val PLAIN_GOES_BELOW = 0.88f
private const val PLAIN_TOP = 0.05f
private const val FAR_JUMP = 8
private const val STAGING = 4

/* How a line of the page is drawn, by where it stands from the current one. */
internal data class PageLineLook(val alpha: Float, val scale: Float, val blur: Float)

internal fun pageLineLook(index: Int, current: Int, nearAlpha: Float, reading: Boolean): PageLineLook {
    val look = when {
        index == current -> PageLineLook(1f, CURRENT_SCALE, 0f)
        index == current + 1 -> PageLineLook(nearAlpha, 0.98f, 5f)
        index < current -> PageLineLook(0.24f, 0.93f, if (index == current - 1) 5f else 12f)
        else -> PageLineLook(0.38f, 0.95f, 12f)
    }
    return if (reading && index != current) look.copy(alpha = nearAlpha, blur = 0f) else look
}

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
    LaunchedEffect(state, follows, motion) {
        if (follows) snapshotFlow { state.centre.coerceAtLeast(0) }.collectLatest { list.moveOnTo(it, motion) }
    }
    BoxWithConstraints(modifier = modifier) {
        LazyColumn(
            state = list,
            userScrollEnabled = scrolls,
            contentPadding = PaddingValues(top = rest ?: (maxHeight * REST_FRACTION).coerceAtLeast(minOf(restLeast, maxHeight / 4)), bottom = maxHeight * ROOM_BELOW_LAST),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, words ->
                val lineLook = remember(state, index, nearAlpha, reading) { derivedStateOf { pageLineLook(index, state.centre, nearAlpha, reading) } }
                FlowingLine(
                    line = words,
                    type = type,
                    look = lineLook,
                    motion = motion,
                    shows = { if (index == state.centre) 1f else list.shows(index, type.space, room?.invoke(), density) },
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

private fun LazyListState.shows(line: Int, space: Dp, room: Dp?, density: Density, below: Float = GOES_BELOW): Float = with(density) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == line } ?: return 1f
    val top = item.offset - layoutInfo.viewportStartOffset
    lineShows(top.toDp() + space, (top + item.size).toDp() - space, room ?: layoutInfo.viewportSize.height.toDp(), below)
}

private suspend fun LazyListState.moveOnTo(line: Int, motion: Boolean) {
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
        animate(0f, seen.offset.toFloat(), animationSpec = CasaMotion.linesMoveOn) { value, _ -> gone += scrollBy(value - gone) }
    }
}

@Composable
private fun FlowingLine(line: LyricLine, type: LinesType, look: State<PageLineLook>, motion: Boolean, shows: () -> Float, focused: Boolean, onTap: (() -> Unit)?, passed: () -> Float, modifier: Modifier) {
    val target = look.value
    val ring = if (focused) Modifier.lineFocus(CasaTheme.colors, type.space) else Modifier
    /* A television's graphics chip has no time left for blur, nor for drawing the letters anew at every size between two. */
    val slow = LocalWindowLayout.current.television
    val spec = if (motion) CasaMotion.lineLights else snap()
    val alpha = animateFloatAsState(target.alpha, spec, label = "lineAlpha")
    val scale = animateFloatAsState(target.scale, if (slow) snap() else spec, label = "lineScale")
    val blur = animateFloatAsState(if (motion && !slow) target.blur else 0f, spec, label = "lineBlur")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onTap == null) Modifier else Modifier.pressed(onTap))
            .graphicsLayer {
                this.alpha = alpha.value * shows()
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
            Text(text = line.text, style = type.style, color = CasaTheme.colors.text, modifier = Modifier.fillMaxWidth(LINE_WIDTH).wrapContentWidth(Alignment.Start).then(ring))
        }
    }
}

/* The focus of a line that has no surface of its own. */
private fun Modifier.lineFocus(colors: CasaColors, space: Dp): Modifier = drawBehind {
    val (across, down) = blurRoom.toPx() / CURRENT_SCALE to space.toPx() * 0.6f
    val stroke = CasaSpace.focusRingWidth.toPx()
    val topLeft = Offset(stroke / 2 - across, -down)
    val ring = Size(size.width + (across - stroke / 2) * 2, size.height + down * 2)
    val corner = CornerRadius(lineCorner.toPx())
    drawRoundRect(colors.fillFocused, topLeft, ring, corner)
    drawRoundRect(colors.focus, topLeft, ring, corner, style = Stroke(stroke))
}
