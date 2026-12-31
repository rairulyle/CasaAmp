package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.comesInto
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private const val EDGE_SCROLL_PER_SECOND = 8f
private const val NANOS = 1_000_000_000f
private const val STEP_MILLIS = 120L

internal fun <T> List<T>.movedTo(item: T, place: Int): List<T> = (this - item).let { others -> others.take(place) + item + others.drop(place) }

/* The row over whose place the middle of the one that is held is: the last one from below them all. */
internal fun <T> placeUnder(middle: Float, rows: List<T>, end: (T) -> Int): T? = rows.firstOrNull { middle < end(it) } ?: rows.lastOrNull()

/* Rows of a lazy list that change places among themselves, each known by its key in the list. A finger drags one, and with keys
   it is picked up, moved and put down. The list only follows once it is put down. Compose has the motion of the others for this,
   but no component for the drag itself. */
@Stable
internal class Reordering(private val list: LazyListState, private val scope: CoroutineScope, private val onDrop: (List<String>) -> Unit, private val onSwap: () -> Unit) {
    private var given = emptyList<String>()
    private var keys by mutableStateOf<List<String>?>(null)
    private var fingerTop by mutableFloatStateOf(0f)
    private val settling = Animatable(0f)
    private var settles by mutableStateOf<String?>(null)

    var held by mutableStateOf<String?>(null)
        private set
    var byFinger by mutableStateOf(false)
        private set

    fun shown(rows: List<String>): List<String> = keys?.filter { it in rows }?.let { it + (rows - it.toSet()) } ?: rows

    /* The rows as they are by now, also while one is held. */
    fun follow(rows: List<String>) {
        if (rows == given) return
        given = rows
        val id = held
        if (id == null || id !in rows) {
            held = null
            keys = null
        } else {
            keys = shown(rows)
        }
    }

    fun pick(id: String, byFinger: Boolean) {
        if (held != null || id !in given) return
        this.byFinger = byFinger
        fingerTop = itemOf(id)?.offset?.toFloat() ?: 0f
        keys = shown(given)
        held = id
    }

    fun step(by: Int) {
        val order = keys ?: return
        val place = order.indexOf(held ?: return) + by
        if (place in order.indices) place(order, place)
    }

    fun drag(by: Float) {
        fingerTop += by
        swap()
    }

    fun drop() {
        val id = held ?: return
        if (byFinger) settle(id, shiftOf(id))
        held = null
        val order = keys
        if (order == null || order == given) keys = null else onDrop(order)
    }

    fun cancel() {
        val id = held ?: return
        if (byFinger) settle(id, shiftOf(id))
        held = null
        keys = null
    }

    /* How far from its place a row is drawn. */
    fun shiftOf(id: String): Float = when (id) {
        held -> if (byFinger) itemOf(id)?.let { fingerTop - it.offset } ?: 0f else 0f
        settles -> settling.value
        else -> 0f
    }

    fun isLifted(id: String) = id == held || id == settles

    fun followsFinger(id: String) = id == held && byFinger || id == settles

    /* By how much the list has to scroll for the row a finger holds at its edge, as long as there are rows to go past. */
    fun edgeOverrun(edge: Float): Float {
        val item = held?.let(::itemOf) ?: return 0f
        val order = keys ?: return 0f
        val info = list.layoutInfo
        val above = info.viewportStartOffset + edge - fingerTop
        val below = fingerTop + item.size - (info.viewportEndOffset - edge)
        val first = itemOf(order.first())
        val last = itemOf(order.last())
        return when {
            above > 0 && (first == null || first.offset < info.viewportStartOffset + edge) -> -above
            below > 0 && (last == null || last.offset + last.size > info.viewportEndOffset - edge) -> below
            else -> 0f
        }
    }

    suspend fun scroll(by: Float) {
        list.scrollBy(by)
        swap()
    }

    private fun swap() {
        val order = keys ?: return
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key in order }
        val seen = rows.map { it.key }
        /* The last swap is not laid out yet. */
        if (seen != order.filter { it in seen }) return
        val own = rows.firstOrNull { it.key == held } ?: return
        val over = placeUnder(fingerTop + own.size / 2f, rows) { it.offset + it.size } ?: return
        if (over.key != held) place(order, order.indexOf(over.key))
    }

    private fun place(order: List<String>, place: Int) {
        val id = held ?: return
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }?.key
        /* A list keeps the row it showed first in view, wherever that one goes. */
        if (first == id || first == order[place]) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        keys = order.movedTo(id, place)
        onSwap()
    }

    private fun settle(id: String, from: Float) {
        settles = id
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            settling.snapTo(from)
            settling.animateTo(0f, CasaMotion.pageFades)
            settles = null
        }
    }

    private fun itemOf(id: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
}

@Composable
internal fun Reordering.ScrollsAtEdges() {
    val edge = with(LocalDensity.current) { (ExpandableRowHeight / 2).toPx() }
    val dragged = held != null && byFinger
    LaunchedEffect(this, dragged, edge) {
        if (!dragged) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val by = edgeOverrun(edge) * EDGE_SCROLL_PER_SECOND * (now - last) / NANOS
            last = now
            if (abs(by) > 0f) scroll(by)
        }
    }
}

/* What the row does in its list. The one a finger holds goes with the finger and not to its place. */
@Composable
internal fun Modifier.reorders(reordering: Reordering, id: String, item: LazyItemScope): Modifier {
    val moves = if (reordering.followsFinger(id)) with(item) { Modifier.animateItem(placementSpec = null) } else Modifier.comesInto(item)
    return this
        .zIndex(if (reordering.isLifted(id)) 1f else 0f)
        .then(moves)
        .graphicsLayer { translationY = reordering.shiftOf(id) }
}

/* For a handle, which nothing else is done with, so it has its row from the touch on. */
internal fun Modifier.dragsRowAtOnce(reordering: Reordering, id: String): Modifier = pointerInput(reordering, id) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        reordering.pick(id, byFinger = true)
        val lifted = verticalDrag(down.id) { change ->
            reordering.drag(change.positionChange().y)
            change.consume()
        }
        if (lifted) reordering.drop() else reordering.cancel()
    }
}

/* For the rest of a row: the finger rests first, as it could mean to scroll. */
internal fun Modifier.dragsRowOnceHeld(reordering: Reordering, id: String): Modifier = pointerInput(reordering, id) {
    detectDragGesturesAfterLongPress(onDragStart = { reordering.pick(id, byFinger = true) }, onDragEnd = reordering::drop, onDragCancel = reordering::cancel) { change, by ->
        change.consume()
        reordering.drag(by.y)
    }
}

/* The keys of a row that is picked up: Up and Down move it, a held one at a pace the eye can follow, and the row keeps the focus. */
@Composable
internal fun Modifier.movesByKeys(reordering: Reordering, id: String): Modifier {
    if (reordering.held != id || reordering.byFinger) return this
    val throttle = rememberKeyThrottle(if (LocalEffects.current.motion) STEP_MILLIS else 0)
    return onPreviewKeyEvent { event ->
        val by = when (event.key) {
            Key.DirectionUp -> -1
            Key.DirectionDown -> 1
            Key.DirectionLeft, Key.DirectionRight -> 0
            else -> return@onPreviewKeyEvent false
        }
        if (by != 0 && event.type == KeyEventType.KeyDown && throttle.accepts(event)) reordering.step(by)
        true
    }
}
