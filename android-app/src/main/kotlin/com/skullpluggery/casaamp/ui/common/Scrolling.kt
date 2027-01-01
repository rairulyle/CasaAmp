package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.fadingIntoBackground
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/* Room kept between a focused item and the edges, for its focus ring and scale. */
val ScrollRoom = CasaSpace.control

/* The laid-out items (rows, in a grid) as starts and sizes, refilled in place: a scroll asks for them at
   every frame of its animation. */
internal class Spans {
    var count = 0
        private set
    private var starts = FloatArray(INITIAL_SPANS)
    private var sizes = FloatArray(INITIAL_SPANS)

    fun start(i: Int) = starts[i]

    fun size(i: Int) = sizes[i]

    fun end(i: Int) = starts[i] + sizes[i]

    fun clear() {
        count = 0
    }

    fun add(start: Float, size: Float) {
        if (count == starts.size) {
            starts = starts.copyOf(count * 2)
            sizes = sizes.copyOf(count * 2)
        }
        starts[count] = start
        sizes[count] = size
        count++
    }
}

private const val INITIAL_SPANS = 16

/* At rest the top edge of a list or grid is always the start of an item (a row, in a grid), so nothing is
   cut through there. The focused rect, widened to the whole item holding it when that fits (a card's label,
   a header around its buttons), is brought inside `room` of both edges by moving the item start nearest to
   the top edge's slot there; that choice is the same at every frame of the animation, so the scroll ends
   aligned. With no such start laid out, it falls back to the smallest move that shows the rect. Any start
   can reach the top edge only with enough bottom padding: see AlignedScrolling. */
internal fun alignedScrollDistance(offset: Float, extent: Float, containerSize: Float, room: Float, items: Spans): Float {
    var holder = -1
    for (i in 0 until items.count) {
        if (items.start(i) <= offset && offset + extent <= items.end(i) && items.size(i) <= containerSize - 2 * room) {
            holder = i
            break
        }
    }
    val top = if (holder >= 0) items.start(holder) else offset
    val bottom = if (holder >= 0) items.end(holder) else offset + extent
    val lowest = bottom - containerSize + 2 * room
    var aligned = Float.NaN
    for (i in 0 until items.count) {
        val start = items.start(i)
        if (start >= lowest && start <= top && (aligned.isNaN() || abs(start - room) < abs(aligned - room))) aligned = start
    }
    return when {
        !aligned.isNaN() -> aligned - room
        top < room -> top - room
        bottom > containerSize - room -> bottom - containerSize + room
        else -> 0f
    }
}

/* The focused rect's item (its row, in a grid) always goes to the top edge's slot, even when it already shows. */
internal fun pinnedScrollDistance(offset: Float, extent: Float, room: Float, items: Spans): Float {
    val holder = (0 until items.count).firstOrNull { items.start(it) <= offset && offset + extent <= items.end(it) }
    return (holder?.let(items::start) ?: offset) - room
}

/* What of the page's height lies under the bars that float over it. The page itself keeps clear of them; only what scrolls
   goes on under them, to the window's edge. */
@Immutable
data class UnderBars(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

val LocalUnderBars = compositionLocalOf { UnderBars() }

/* The room a list keeps before its first item and after its last. */
class ListRoom internal constructor(val top: Dp, private val least: Dp, private val viewport: Dp) {
    fun end(lastItem: Dp): Dp = (viewport - top - lastItem).coerceAtLeast(least)
}

/* How high what an aligned list brings into view can be and still show whole. */
internal val LocalShownWhole = compositionLocalOf { Dp.Infinity }

/* `extra` more of a height than there is, reaching over both of its ends. */
fun Modifier.reaching(extra: UnderBars) = layout { measurable, constraints ->
    val (top, bottom) = extra.top.roundToPx() to extra.bottom.roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = if (constraints.minHeight == 0) 0 else constraints.minHeight + top + bottom, maxHeight = constraints.maxHeight + top + bottom))
    layout(placeable.width, constraints.constrainHeight(placeable.height - top - bottom)) { placeable.place(0, -top) }
}

@OptIn(ExperimentalFoundationApi::class)
private class AlignedSpec(private val room: Float, private val top: Float, private val bottom: Float, private val pinned: Boolean, private val fill: (Spans, Float) -> Unit) : BringIntoViewSpec {
    private val spans = Spans()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        spans.clear()
        fill(spans, -top)
        val from = offset - top
        return if (pinned) pinnedScrollDistance(from, size, room, spans) else alignedScrollDistance(from, size, containerSize - top - bottom, room, spans)
    }
}

/* Moves only what is out of view, where a TV list moves every focused row to one height. `margin` is kept at both ends. */
@OptIn(ExperimentalFoundationApi::class)
internal class ScrollOnlyAsNeeded(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val below = offset + size + margin - containerSize
        val above = offset - margin
        return if (above < 0) above else below.coerceIn(0f, above)
    }
}

private fun LazyListState.itemSpans(spans: Spans, by: Float) {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    for (i in visible.indices) spans.add(visible[i].offset - info.viewportStartOffset + by, visible[i].size.toFloat())
}

/* A grid lays its visible items out row by row, so a row is a run of items with the same top. */
private fun LazyGridState.rowSpans(spans: Spans, by: Float) {
    val info = layoutInfo
    var rowTop = Int.MIN_VALUE
    var rowHeight = 0
    val visible = info.visibleItemsInfo
    for (i in visible.indices) {
        val item = visible[i]
        if (item.offset.y != rowTop) {
            if (rowTop != Int.MIN_VALUE) spans.add(rowTop - info.viewportStartOffset + by, rowHeight.toFloat())
            rowTop = item.offset.y
            rowHeight = 0
        }
        rowHeight = maxOf(rowHeight, item.size.height)
    }
    if (rowTop != Int.MIN_VALUE) spans.add(rowTop - info.viewportStartOffset + by, rowHeight.toFloat())
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlignedScrolling(items: (Spans, Float) -> Unit, key: Any, pinned: Boolean, underTopBar: Boolean, content: @Composable (ListRoom) -> Unit) {
    val under = LocalUnderBars.current.run { if (underTopBar) this else copy(top = 0.dp) }
    val density = LocalDensity.current
    val spec = remember(key, density, under, pinned) { with(density) { AlignedSpec(ScrollRoom.toPx(), under.top.toPx(), under.bottom.toPx(), pinned, items) } }
    val layout = LocalWindowLayout.current
    BoxWithConstraints(modifier = Modifier.reaching(under)) {
        /* Only focus moves by whole items: a list moved by a finger ends with its last one, clear of the bars or the system's one. */
        val viewport = if (layout.television) maxHeight else 0.dp
        val least = if (layout.television) ScrollRoom else if (under.bottom > 0.dp) under.bottom + ScrollRoom else maxOf(ScrollRoom, layout.edges.bottom)
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec, LocalShownWhole provides maxHeight - under.top - under.bottom - ScrollRoom * 2) {
            content(ListRoom(under.top + ScrollRoom, least, viewport))
        }
    }
}

/* `content` gets its list's room, with a bottom padding that lets any item, the last one `lastItem` tall, reach the top edge.
   With `pinned` the focused item is always the first one shown. A list right under the page's upper end, with nothing that
   stands still over it, goes on `underTopBar` as well. */
@Composable
fun AlignedScrolling(state: LazyListState, pinned: Boolean = false, underTopBar: Boolean = false, content: @Composable (ListRoom) -> Unit) =
    AlignedScrolling(state::itemSpans, state, pinned, underTopBar, content)

@Composable
fun AlignedScrolling(state: LazyGridState, pinned: Boolean = false, content: @Composable (ListRoom) -> Unit) =
    AlignedScrolling(state::rowSpans, state, pinned, underTopBar = false, content)

/* How much of the last, partly shown item shows above the bottom edge. */
fun LazyListState.bottomCut(): Float {
    val info = layoutInfo
    val end = info.viewportSize.height
    val visible = info.visibleItemsInfo
    for (i in visible.lastIndex downTo 0) {
        val top = visible[i].offset - info.viewportStartOffset
        if (top < end) return if (top + visible[i].size > end) (end - top).toFloat() else 0f
    }
    return 0f
}

fun LazyGridState.bottomCut(): Float {
    val info = layoutInfo
    val end = info.viewportSize.height
    val visible = info.visibleItemsInfo
    for (i in visible.lastIndex downTo 0) {
        val top = visible[i].offset.y - info.viewportStartOffset
        if (top < end) return if (top + visible[i].size.height > end) (end - top).toFloat() else 0f
    }
    return 0f
}

/* How long the top item's fade is: as far as the item has gone above where a list's first one starts, and no longer than what
   still shows of it under `edge`, so that the item after it, which may have focus, stays clear. */
internal fun topFade(gone: Float, end: Float, edge: Float, longest: Float): Float = minOf(gone, end - edge, longest).coerceAtLeast(0f)

fun LazyListState.topCut(edge: Float, longest: Float): Float {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    for (i in visible.indices) {
        val end = visible[i].offset + visible[i].size - info.viewportStartOffset.toFloat()
        if (end > edge) return topFade(-visible[i].offset.toFloat(), end, edge, longest)
    }
    return 0f
}

fun LazyGridState.topCut(edge: Float, longest: Float): Float {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    for (i in visible.indices) {
        val end = visible[i].offset.y + visible[i].size.height - info.viewportStartOffset.toFloat()
        if (end > edge) return topFade(-visible[i].offset.y.toFloat(), end, edge, longest)
    }
    return 0f
}

/* What goes under something that stands still above a list fades out there; with focus, only in the room above the focused item.
   On a television, whose lists move by whole items, fades out exactly the part of an item cut by the bottom edge, so a cut
   reads as "more below". A list moved by a finger goes on to the window's edge, under the bars. Above the top item's room the
   previous item's last few pixels would show when items are spaced closer than that room, so that strip is hidden, unless the
   list goes on there `underTopBar`. */
@Composable
fun Modifier.scrollEdges(spacing: Dp, underTopBar: Boolean = false, topCut: (edge: Float, longest: Float) -> Float, bottomCut: () -> Float): Modifier {
    val goesOn = underTopBar && LocalUnderBars.current.top > 0.dp
    val hidden = if (goesOn) 0.dp else (ScrollRoom - spacing).coerceAtLeast(0.dp)
    val longest = if (goesOn) 0.dp else if (byTouch()) edgeFade else ScrollRoom - hidden
    val television = LocalWindowLayout.current.television
    return fadingIntoBackground {
        clipRect(top = hidden.toPx()) { this@fadingIntoBackground.drawContent() }
        val edge = hidden.toPx()
        fadeBand(edge, edge + topCut(edge, longest.toPx()), topAlpha = 1f, bottomAlpha = 0f)
        if (television) fadeBand(size.height - bottomCut().coerceIn(0f, size.height), size.height, topAlpha = 0f, bottomAlpha = 1f)
    }
}

/* How long the fade is where a list or a row goes on past an edge. */
internal val edgeFade = 32.dp

/* More than the fade, so that the start of the neighbor shows clear of it. */
private val besideRoom = 64.dp

/* How long the fades at the start and the end of a row are, each growing with what is hidden there. */
internal fun sideFades(scrolled: Int, hidden: Int, longest: Float): Pair<Float, Float> =
    scrolled.toFloat().coerceIn(0f, longest) to (hidden - scrolled).toFloat().coerceIn(0f, longest)

/* Where a chip stands in its row, in pixels from the row's start. */
internal data class ChipPlace(val start: Int, val end: Int)

/* How much of a row's room to leave free at its end, so that the edge runs through a chip with a good part on either side:
   an edge that falls between two chips looks like the end of the row. Nothing where all of them fit. */
internal fun endTrim(chips: List<ChipPlace>, room: Int, shown: Float, hidden: Float): Int {
    if (chips.isEmpty() || chips.last().end <= room) return 0
    val edge = chips.asReversed().firstNotNullOfOrNull { chip ->
        val size = chip.end - chip.start
        val latest = minOf(room, (chip.end - minOf(hidden, size * MOST_HIDDEN)).toInt())
        latest.takeIf { it >= chip.start + minOf(shown, size * MOST_SHOWN) }
    }
    return room - (edge ?: room)
}

private const val MOST_HIDDEN = 0.3f
private const val MOST_SHOWN = 0.5f

/* Places the chips and tells where they stand. */
private class ChipArrangement(gap: Dp, private val onPlaced: (List<ChipPlace>) -> Unit) : Arrangement.Horizontal {
    private val arrangement = Arrangement.spacedBy(gap)
    override val spacing: Dp = arrangement.spacing

    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
        with(arrangement) { arrange(totalSize, sizes, layoutDirection, outPositions) }
        onPlaced(
            sizes.indices.map { i ->
                val start = if (layoutDirection == LayoutDirection.Ltr) outPositions[i] else totalSize - outPositions[i] - sizes[i]
                ChipPlace(start, start + sizes[i])
            },
        )
    }
}

/* A row of chips that can be longer than its room: what is cut at an edge fades, so it reads as going on, and a chip comes
   whole into view with the start of the next one when it takes focus or is the `chosen` one, also where the row or its
   room changes around it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScrollingChips(chosen: Int, gap: Dp, startRoom: Dp, endRoom: Dp, modifier: Modifier = Modifier, rowModifier: Modifier = Modifier, chips: @Composable RowScope.() -> Unit) {
    val state = rememberScrollState()
    val density = LocalDensity.current
    val beside = with(density) { besideRoom.toPx() }
    val fade = with(density) { edgeFade.toPx() }
    val before = with(density) { startRoom.roundToPx() }
    val spec = remember(beside) { ScrollOnlyAsNeeded(beside) }
    var places by remember { mutableStateOf(emptyList<ChipPlace>()) }
    /* Without the `endTrim`. */
    var room by remember { mutableIntStateOf(0) }
    var shown by remember { mutableIntStateOf(-1) }
    val arrangement = remember(gap, before) { ChipArrangement(gap) { placed -> places = placed.map { ChipPlace(it.start + before, it.end + before) } } }
    LaunchedEffect(chosen, places, room) {
        val chip = places.getOrNull(chosen) ?: return@LaunchedEffect
        val target = state.value + spec.calculateScrollDistance((chip.start - state.value).toFloat(), (chip.end - chip.start).toFloat(), room.toFloat()).roundToInt()
        val moves = shown >= 0 && shown != chosen
        shown = chosen
        if (target != state.value) if (moves) state.animateScrollTo(target) else state.scrollTo(target)
    }
    val trimmed = Modifier.layout { measurable, constraints ->
        val full = constraints.maxWidth
        room = full - endTrim(places, full, shown = beside, hidden = fade)
        val row = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, room), maxWidth = room))
        layout(maxOf(row.width, constraints.minWidth), row.height) { row.placeRelative(0, 0) }
    }
    val fading = Modifier.fadingIntoBackground {
        drawContent()
        val (start, end) = sideFades(state.value, state.maxValue, fade)
        val (left, right) = if (layoutDirection == LayoutDirection.Ltr) start to end else end to start
        fadeSide(0f, left, leftAlpha = 1f, rightAlpha = 0f)
        fadeSide(size.width - right, size.width, leftAlpha = 0f, rightAlpha = 1f)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        Row(
            modifier = modifier.then(trimmed).then(fading).horizontalScroll(state).padding(start = startRoom, end = endRoom).then(rowModifier),
            horizontalArrangement = arrangement,
            content = chips,
        )
    }
}

private const val TO_TOP_MILLIS = 300
private const val TO_TOP_ITEMS = 2

/* A screen's main list as the frame sees it: whether it is at its top, and a quick way back there. */
interface ScrollTarget {
    val atTop: Boolean
    suspend fun toTop(animated: Boolean)
}

@Stable
class ContentScroll {
    var target by mutableStateOf<ScrollTarget?>(null)

    /* Back has just jumped the screen to its top: the next way into the content is its first row. Cleared once
       focus is in the content again. */
    var jumpedToTop by mutableStateOf(false)

    val scrolled: Boolean get() = target?.atTop == false
}

val LocalContentScroll = staticCompositionLocalOf<ContentScroll?> { null }

/* A far list first jumps to a couple of items from its top, so the eased part is short wherever it starts.
   The ease uses the laid-out items' average extent; the last step lands exactly on the top. */
private class ListTop(
    private val state: ScrollableState,
    private val atTopState: State<Boolean>,
    private val first: () -> Int,
    private val offset: () -> Int,
    private val averageExtent: () -> Float,
    private val jump: suspend (Int) -> Unit,
) : ScrollTarget {
    override val atTop: Boolean get() = atTopState.value

    override suspend fun toTop(animated: Boolean) {
        if (!animated) return jump(0)
        if (first() > TO_TOP_ITEMS) jump(TO_TOP_ITEMS)
        state.animateScrollBy(-(first() * averageExtent() + offset()), tween(TO_TOP_MILLIS, easing = FastOutSlowInEasing))
        jump(0)
    }
}

@Composable
private fun ReportScroll(target: () -> ScrollTarget, key: Any) {
    val holder = LocalContentScroll.current ?: return
    DisposableEffect(holder, key) {
        val reported = target()
        holder.target = reported
        onDispose { if (holder.target === reported) holder.target = null }
    }
}

/* Tells the frame this list is the screen's main one, for Back's jump to the top. */
@Composable
fun ReportScroll(state: LazyListState) = ReportScroll(
    target = {
        ListTop(
            state = state,
            atTopState = derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 },
            first = { state.firstVisibleItemIndex },
            offset = { state.firstVisibleItemScrollOffset },
            averageExtent = {
                val info = state.layoutInfo
                info.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { items -> items.sumOf { it.size }.toFloat() / items.size + info.mainAxisItemSpacing } ?: 0f
            },
            jump = { state.scrollToItem(it) },
        )
    },
    key = state,
)

@Composable
fun ReportScroll(state: LazyGridState) = ReportScroll(
    target = {
        ListTop(
            state = state,
            atTopState = derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 },
            first = { state.firstVisibleItemIndex },
            offset = { state.firstVisibleItemScrollOffset },
            averageExtent = {
                val info = state.layoutInfo
                val columns = info.visibleItemsInfo.map { it.column }.distinct().size.coerceAtLeast(1)
                info.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { items -> items.maxOf { it.size.height }.toFloat() / columns + info.mainAxisItemSpacing / columns } ?: 0f
            },
            jump = { state.scrollToItem(it) },
        )
    },
    key = state,
)

/* For a list that starts further on, whose first item is not its top: `restart` loads it again from there. */
@Composable
fun ReportScroll(restart: () -> Unit) = ReportScroll(
    target = {
        object : ScrollTarget {
            override val atTop = false

            override suspend fun toTop(animated: Boolean) = restart()
        }
    },
    key = Unit,
)

/* Whether focus coming into the screen should go to its first row rather than back where it was. */
@Composable
fun entersFirstRow(): Boolean = LocalContentScroll.current?.jumpedToTop == true

private const val SCROLL_STEP_FRACTION = 0.6f

/* On a list of text: it takes focus itself, and Up and Down scroll it until it ends, where they go on. */
@Composable
internal fun Modifier.scrolledByKeys(list: LazyListState): Modifier {
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    return onKeyEvent { event ->
        val step = list.layoutInfo.viewportSize.height * SCROLL_STEP_FRACTION
        val distance = when (event.key) {
            Key.DirectionDown -> step.takeIf { list.canScrollForward }
            Key.DirectionUp -> (-step).takeIf { list.canScrollBackward }
            else -> null
        } ?: return@onKeyEvent false
        if (event.type == KeyEventType.KeyDown) scope.launch { list.scrollStep(distance, motion) }
        true
    }.focusable()
}

private suspend fun LazyListState.scrollStep(distance: Float, motion: Boolean) {
    if (motion) animateScrollBy(distance) else scrollBy(distance)
}
