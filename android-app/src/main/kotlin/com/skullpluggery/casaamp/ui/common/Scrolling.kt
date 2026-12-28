package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.fadingIntoBackground
import kotlin.math.abs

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

@OptIn(ExperimentalFoundationApi::class)
private class AlignedSpec(private val room: Float, private val pinned: Boolean, private val fill: (Spans) -> Unit) : BringIntoViewSpec {
    private val spans = Spans()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        spans.clear()
        fill(spans)
        return if (pinned) pinnedScrollDistance(offset, size, room, spans) else alignedScrollDistance(offset, size, containerSize, room, spans)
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

private fun LazyListState.itemSpans(spans: Spans) {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    for (i in visible.indices) spans.add((visible[i].offset - info.viewportStartOffset).toFloat(), visible[i].size.toFloat())
}

/* A grid lays its visible items out row by row, so a row is a run of items with the same top. */
private fun LazyGridState.rowSpans(spans: Spans) {
    val info = layoutInfo
    var rowTop = Int.MIN_VALUE
    var rowHeight = 0
    val visible = info.visibleItemsInfo
    for (i in visible.indices) {
        val item = visible[i]
        if (item.offset.y != rowTop) {
            if (rowTop != Int.MIN_VALUE) spans.add((rowTop - info.viewportStartOffset).toFloat(), rowHeight.toFloat())
            rowTop = item.offset.y
            rowHeight = 0
        }
        rowHeight = maxOf(rowHeight, item.size.height)
    }
    if (rowTop != Int.MIN_VALUE) spans.add((rowTop - info.viewportStartOffset).toFloat(), rowHeight.toFloat())
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlignedScrolling(items: (Spans) -> Unit, key: Any, pinned: Boolean, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) {
    val room = with(LocalDensity.current) { ScrollRoom.toPx() }
    val spec = remember(key, room, pinned) { AlignedSpec(room, pinned, items) }
    val layout = LocalWindowLayout.current
    BoxWithConstraints {
        /* Only focus moves by whole items: a list moved by a finger ends with its last one, clear of the system's bar. */
        val viewport = if (layout.television) maxHeight else 0.dp
        val least = if (layout.television) ScrollRoom else maxOf(ScrollRoom, layout.edges.bottom)
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            content { lastItem -> (viewport - ScrollRoom - lastItem).coerceAtLeast(least) }
        }
    }
}

/* `content` gets the bottom padding that lets any item, the last one `lastItem` tall, reach the top edge. With
   `pinned` the focused item is always the first one shown. */
@Composable
fun AlignedScrolling(state: LazyListState, pinned: Boolean = false, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::itemSpans, state, pinned, content)

@Composable
fun AlignedScrolling(state: LazyGridState, pinned: Boolean = false, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::rowSpans, state, pinned, content)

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

internal fun isCutBelow(offset: Int, size: Int, viewportEnd: Int): Boolean = offset + size > viewportEnd

/* An item that grew past the bottom edge goes to the top, from where all of it shows, or the most there is room for. */
suspend fun LazyListState.showWhole(key: Any, animated: Boolean) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
    if (!isCutBelow(item.offset, item.size, layoutInfo.viewportEndOffset)) return
    if (animated) animateScrollToItem(item.index) else scrollToItem(item.index)
}

/* Fades out exactly the part of an item cut by the bottom edge, so a cut reads as "more below". Above the
   top item's room the previous item's last few pixels would show when items are spaced closer than that
   room, so that strip is hidden. Nothing outside the list is drawn. A list moved by a finger rests anywhere, so there
   only its last strip fades. */
@Composable
fun Modifier.scrollEdges(spacing: Dp, bottomCut: () -> Float): Modifier {
    val longestFade = if (LocalWindowLayout.current.television) Dp.Infinity else touchedFade
    return fadingIntoBackground {
        val hidden = (ScrollRoom - spacing).toPx().coerceAtLeast(0f)
        clipRect(top = hidden) { this@fadingIntoBackground.drawContent() }
        val height = bottomCut().coerceIn(0f, minOf(size.height, longestFade.toPx()))
        fadeBand(size.height - height, size.height, topAlpha = 0f, bottomAlpha = 1f)
    }
}

private val touchedFade = 48.dp

private val sideFade = 32.dp

/* More than the fade, so that the start of the neighbor shows clear of it. */
private val besideRoom = 64.dp

/* How long the fades at the start and the end of a row are, each growing with what is hidden there. */
internal fun sideFades(scrolled: Int, hidden: Int, longest: Float): Pair<Float, Float> =
    scrolled.toFloat().coerceIn(0f, longest) to (hidden - scrolled).toFloat().coerceIn(0f, longest)

/* A row of chips that can be longer than its room: what is cut at an edge fades, so it reads as going on, and focus
   brings a chip whole into view with the start of the next one. For a finger see `shownWhenChosen`. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScrollingChips(modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    val state = rememberScrollState()
    val margin = if (showsPointerControls()) 0f else with(LocalDensity.current) { besideRoom.toPx() }
    val spec = remember(margin) { ScrollOnlyAsNeeded(margin) }
    val fading = Modifier.fadingIntoBackground {
        drawContent()
        val (start, end) = sideFades(state.value, state.maxValue, sideFade.toPx())
        val (left, right) = if (layoutDirection == LayoutDirection.Ltr) start to end else end to start
        fadeSide(0f, left, leftAlpha = 1f, rightAlpha = 0f)
        fadeSide(size.width - right, size.width, leftAlpha = 0f, rightAlpha = 1f)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { content(modifier.then(fading).horizontalScroll(state)) }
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
