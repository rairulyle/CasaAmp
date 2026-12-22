package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.fadingIntoBackground
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalFoundationApi::class)
private class AlignedSpec(private val room: Float, private val fill: (Spans) -> Unit) : BringIntoViewSpec {
    private val spans = Spans()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        spans.clear()
        fill(spans)
        return alignedScrollDistance(offset, size, containerSize, room, spans)
    }
}

/* The first item's start reaches up over the `lead` above it, so focus coming back to it brings the lead back too. */
private fun LazyListState.itemSpans(spans: Spans, lead: Float) {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    for (i in visible.indices) {
        val above = if (visible[i].index == 0) lead else 0f
        spans.add(visible[i].offset - info.viewportStartOffset - above, visible[i].size + above)
    }
}

/* A grid lays its visible items out row by row, so a row is a run of items with the same top. */
private fun LazyGridState.rowSpans(spans: Spans, lead: Float) {
    val info = layoutInfo
    var rowTop = Int.MIN_VALUE
    var rowHeight = 0
    val visible = info.visibleItemsInfo
    var above = if (visible.firstOrNull()?.index == 0) lead else 0f
    for (i in visible.indices) {
        val item = visible[i]
        if (item.offset.y != rowTop) {
            if (rowTop != Int.MIN_VALUE) {
                spans.add(rowTop - info.viewportStartOffset - above, rowHeight + above)
                above = 0f
            }
            rowTop = item.offset.y
            rowHeight = 0
        }
        rowHeight = maxOf(rowHeight, item.size.height)
    }
    if (rowTop != Int.MIN_VALUE) spans.add(rowTop - info.viewportStartOffset - above, rowHeight + above)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlignedScrolling(items: (Spans, lead: Float) -> Unit, key: Any, lead: Dp, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) {
    val room = with(LocalDensity.current) { ScrollRoom.toPx() }
    val leadPx = with(LocalDensity.current) { lead.toPx() }
    val spec = remember(key, room, leadPx) { AlignedSpec(room) { items(it, leadPx) } }
    BoxWithConstraints {
        val viewport = maxHeight
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            content { lastItem -> (viewport - ScrollRoom - lastItem).coerceAtLeast(ScrollRoom) }
        }
    }
}

/* `content` gets the bottom padding that lets any item, the last one `lastItem` tall, reach the top edge. `lead` is
   room the list keeps above its first item, on top of ScrollRoom in its content padding, that scrolls away with it. */
@Composable
fun AlignedScrolling(state: LazyListState, lead: Dp = 0.dp, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::itemSpans, state, lead, content)

@Composable
fun AlignedScrolling(state: LazyGridState, lead: Dp = 0.dp, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::rowSpans, state, lead, content)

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

/* Fades out exactly the part of an item cut by the bottom edge, so a cut reads as "more below". Above the
   top item's room the previous item's last few pixels would show when items are spaced closer than that
   room, so that strip is hidden. Nothing outside the list is drawn. */
fun Modifier.scrollEdges(spacing: Dp, bottomCut: () -> Float): Modifier = fadingIntoBackground {
    val hidden = (ScrollRoom - spacing).toPx().coerceAtLeast(0f)
    clipRect(top = hidden) { this@fadingIntoBackground.drawContent() }
    val height = bottomCut().coerceIn(0f, size.height)
    fadeBand(size.height - height, size.height, topAlpha = 0f, bottomAlpha = 1f)
}

private const val TO_TOP_MILLIS = 300
private const val TO_TOP_ITEMS = 2

/* A screen's main list as the frame sees it: whether it is at its top, and a quick way back there. */
interface ScrollTarget {
    val atTop: Boolean

    /* How much of the lead above the first item still shows, from 1 at the top to 0 once it has scrolled away;
       1 for a list without one. */
    val leadShown: Float
    suspend fun toTop(animated: Boolean)
}

@Stable
class ContentScroll {
    var target by mutableStateOf<ScrollTarget?>(null)

    /* Back has just jumped the screen to its top: the next way into the content is its first row. Cleared once
       focus is in the content again. */
    var jumpedToTop by mutableStateOf(false)

    val scrolled: Boolean get() = target?.atTop == false

    private val collapse = Animatable(0f)
    private var following by mutableStateOf(false)
    private val collapseGoal: Float get() = collapseGoal(target?.leadShown ?: 1f)

    /* How far the hero has collapsed, from 0 to 1. A list restored already scrolled starts out collapsed, from its
       first frame. */
    val heroCollapsed: Float get() = if (following) collapse.value else collapseGoal

    suspend fun followCollapse(motion: Boolean) {
        snapshotFlow { target }.first { it != null }
        collapse.snapTo(collapseGoal)
        following = true
        snapshotFlow { collapseGoal }.collectLatest { collapse.animateTo(it, if (motion) tween(COLLAPSE_MILLIS, easing = LinearOutSlowInEasing) else snap()) }
    }
}

private const val COLLAPSE_MILLIS = 250

/* The hero makes way as soon as the first row starts to leave, and comes back only once that row is nearly home,
   so a row crosses as little of the artwork as it can. */
internal fun collapseGoal(leadShown: Float): Float = if (leadShown < 0.9f) 1f else 0f

/* `firstItemAt` is how far the first item is from where it rests at the top, null when it is not laid out. */
internal fun leadShown(firstItemAt: Int?, lead: Int): Float = when {
    lead <= 0 -> 1f
    firstItemAt == null -> 0f
    else -> (1f + firstItemAt.toFloat() / lead).coerceIn(0f, 1f)
}

val LocalContentScroll = staticCompositionLocalOf<ContentScroll?> { null }

/* A far list first jumps to a couple of items from its top, so the eased part is short wherever it starts.
   The ease uses the laid-out items' average extent; the last step lands exactly on the top. */
private class ListTop(
    private val state: ScrollableState,
    private val atTopState: State<Boolean>,
    private val first: () -> Int,
    private val offset: () -> Int,
    private val lead: Int,
    private val firstItemAt: () -> Int?,
    private val averageExtent: () -> Float,
    private val jump: suspend (Int) -> Unit,
) : ScrollTarget {
    override val atTop: Boolean get() = atTopState.value

    override val leadShown: Float get() = leadShown(firstItemAt(), lead)

    override suspend fun toTop(animated: Boolean) {
        if (!animated) return jump(0)
        if (first() > TO_TOP_ITEMS) jump(TO_TOP_ITEMS)
        state.animateScrollBy(-(first() * averageExtent() + offset()), tween(TO_TOP_MILLIS, easing = FastOutSlowInEasing))
        jump(0)
    }
}

@Composable
private fun ReportScroll(target: () -> ScrollTarget, key: Any, lead: Int) {
    val holder = LocalContentScroll.current ?: return
    DisposableEffect(holder, key, lead) {
        val reported = target()
        holder.target = reported
        onDispose { if (holder.target === reported) holder.target = null }
    }
}

/* Tells the frame this list is the screen's main one, for Back's jump to the top. As `lead`, in pixels, scrolls
   away, the hero collapses. */
@Composable
fun ReportScroll(state: LazyListState, lead: Int = 0) = ReportScroll(
    target = {
        ListTop(
            state = state,
            atTopState = derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 },
            first = { state.firstVisibleItemIndex },
            offset = { state.firstVisibleItemScrollOffset },
            lead = lead,
            firstItemAt = {
                val item = state.layoutInfo.visibleItemsInfo.firstOrNull()
                if (item != null) item.offset.takeIf { item.index == 0 } else (-state.firstVisibleItemScrollOffset).takeIf { state.firstVisibleItemIndex == 0 }
            },
            averageExtent = {
                val info = state.layoutInfo
                info.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { items -> items.sumOf { it.size }.toFloat() / items.size + info.mainAxisItemSpacing } ?: 0f
            },
            jump = { state.scrollToItem(it) },
        )
    },
    key = state,
    lead = lead,
)

@Composable
fun ReportScroll(state: LazyGridState, lead: Int = 0) = ReportScroll(
    target = {
        ListTop(
            state = state,
            atTopState = derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 },
            first = { state.firstVisibleItemIndex },
            offset = { state.firstVisibleItemScrollOffset },
            lead = lead,
            firstItemAt = {
                val item = state.layoutInfo.visibleItemsInfo.firstOrNull()
                if (item != null) item.offset.y.takeIf { item.index == 0 } else (-state.firstVisibleItemScrollOffset).takeIf { state.firstVisibleItemIndex == 0 }
            },
            averageExtent = {
                val info = state.layoutInfo
                val columns = info.visibleItemsInfo.map { it.column }.distinct().size.coerceAtLeast(1)
                info.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { items -> items.maxOf { it.size.height }.toFloat() / columns + info.mainAxisItemSpacing / columns } ?: 0f
            },
            jump = { state.scrollToItem(it) },
        )
    },
    key = state,
    lead = lead,
)

/* An alpha read only when drawing, such as how far the hero has collapsed. The layer only scales
   the alpha of what it holds, so nothing is drawn offscreen, and a change redraws it without recomposing. */
fun Modifier.drawnWithAlpha(alpha: () -> Float): Modifier = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/* Whether focus coming into the screen should go to its first row rather than back where it was. */
@Composable
fun entersFirstRow(): Boolean = LocalContentScroll.current?.jumpedToTop == true
