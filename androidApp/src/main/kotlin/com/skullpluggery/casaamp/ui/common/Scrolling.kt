package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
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
private fun AlignedScrolling(items: (Spans) -> Unit, key: Any, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) {
    val room = with(LocalDensity.current) { ScrollRoom.toPx() }
    val spec = remember(key, room) { AlignedSpec(room, items) }
    BoxWithConstraints {
        val viewport = maxHeight
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            content { lastItem -> (viewport - ScrollRoom - lastItem).coerceAtLeast(ScrollRoom) }
        }
    }
}

/* `content` gets the bottom padding that lets any item, the last one `lastItem` tall, reach the top edge. */
@Composable
fun AlignedScrolling(state: LazyListState, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::itemSpans, state, content)

@Composable
fun AlignedScrolling(state: LazyGridState, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) =
    AlignedScrolling(state::rowSpans, state, content)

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
   room, so that strip is hidden. */
fun Modifier.scrollEdges(spacing: Dp, bottomCut: () -> Float): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithCache {
        val hidden = (ScrollRoom - spacing).toPx().coerceAtLeast(0f)
        val fade = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = 0f, endY = 1f)
        onDrawWithContent {
            drawContent()
            if (hidden > 0f) drawRect(Color.Transparent, size = Size(size.width, hidden), blendMode = BlendMode.Clear)
            val height = bottomCut().coerceIn(0f, size.height)
            if (height > 0f) {
                translate(top = size.height - height) {
                    scale(scaleX = 1f, scaleY = height, pivot = Offset.Zero) {
                        drawRect(brush = fade, size = Size(size.width, 1f), blendMode = BlendMode.DstIn)
                    }
                }
            }
        }
    }
