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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import kotlin.math.abs

/* Room kept between a focused item and the edges, for its focus ring and scale. */
val ScrollRoom = CasaSpace.control

internal class Span(val start: Float, val size: Float) {
    val end get() = start + size
}

/* At rest the top edge of a list or grid is always the start of an item (a row, in a grid), so nothing is
   cut through there. The focused rect, widened to the whole item holding it when that fits (a card's label,
   a header around its buttons), is brought inside `room` of both edges by moving the item start nearest to
   the top edge's slot there; that choice is the same at every frame of the animation, so the scroll ends
   aligned. With no such start laid out, it falls back to the smallest move that shows the rect. Any start
   can reach the top edge only with enough bottom padding: see AlignedScrolling. */
internal fun alignedScrollDistance(offset: Float, extent: Float, containerSize: Float, room: Float, items: List<Span>): Float {
    val holder = items.firstOrNull { it.start <= offset && offset + extent <= it.end && it.size <= containerSize - 2 * room }
    val top = holder?.start ?: offset
    val bottom = holder?.end ?: (offset + extent)
    val lowest = bottom - containerSize + 2 * room
    val aligned = items.map { it.start }.filter { it in lowest..top }.minByOrNull { abs(it - room) }
    return when {
        aligned != null -> aligned - room
        top < room -> top - room
        bottom > containerSize - room -> bottom - containerSize + room
        else -> 0f
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class AlignedSpec(private val room: Float, private val items: () -> List<Span>) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        alignedScrollDistance(offset, size, containerSize, room, items())
}

private fun LazyListState.itemSpans(): List<Span> = layoutInfo.let { info ->
    info.visibleItemsInfo.map { Span((it.offset - info.viewportStartOffset).toFloat(), it.size.toFloat()) }
}

private fun LazyGridState.rowSpans(): List<Span> = layoutInfo.let { info ->
    info.visibleItemsInfo.groupBy { it.offset.y }.map { (y, row) ->
        Span((y - info.viewportStartOffset).toFloat(), row.maxOf { it.size.height }.toFloat())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlignedScrolling(items: () -> List<Span>, key: Any, content: @Composable (endRoom: (lastItem: Dp) -> Dp) -> Unit) {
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
fun LazyListState.bottomCut(): Float = layoutInfo.let { info ->
    val end = info.viewportSize.height
    info.visibleItemsInfo.lastOrNull { it.offset - info.viewportStartOffset < end }
        ?.takeIf { it.offset - info.viewportStartOffset + it.size > end }
        ?.let { (end - (it.offset - info.viewportStartOffset)).toFloat() } ?: 0f
}

fun LazyGridState.bottomCut(): Float = layoutInfo.let { info ->
    val end = info.viewportSize.height
    info.visibleItemsInfo.filter { it.offset.y - info.viewportStartOffset < end }
        .maxByOrNull { it.offset.y }
        ?.takeIf { it.offset.y - info.viewportStartOffset + it.size.height > end }
        ?.let { (end - (it.offset.y - info.viewportStartOffset)).toFloat() } ?: 0f
}

/* Fades out exactly the part of an item cut by the bottom edge, so a cut reads as "more below". Above the
   top item's room the previous item's last few pixels would show when items are spaced closer than that
   room, so that strip is hidden. */
fun Modifier.scrollEdges(spacing: Dp, bottomCut: () -> Float): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val hidden = (ScrollRoom - spacing).toPx().coerceAtLeast(0f)
        if (hidden > 0f) drawRect(Color.Transparent, size = Size(size.width, hidden), blendMode = BlendMode.Clear)
        val height = bottomCut().coerceIn(0f, size.height)
        if (height > 0f) {
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - height, endY = size.height),
                topLeft = Offset(0f, size.height - height),
                size = Size(size.width, height),
                blendMode = BlendMode.DstIn,
            )
        }
    }
