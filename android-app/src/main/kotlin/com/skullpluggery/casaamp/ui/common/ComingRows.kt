package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects

/* Whether the panel around is still on its way in: what is in it is then just there, as the panel moves already. */
val LocalPanelComes = compositionLocalOf { false }

/* A row that is still taking its room: what is under it has not come out from behind it yet. */
val LocalOpens = compositionLocalOf { false }

/* A part of a column that comes and goes: what is under it makes room for it and closes up again. `gap` is the space above
   it, which comes and goes with it as the column's own spacing would not. */
@Composable
fun ComingRow(visible: Boolean, modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable () -> Unit) {
    val (comes, goes) = rowChange(LocalEffects.current.motion && !LocalPanelComes.current)
    AnimatedVisibility(visible, modifier, comes, goes, label = "comingRow") { ComingPlace(Modifier.padding(top = gap), leaves = !visible, opens = visible && transition.isRunning, content = content) }
}

/* The same beside something in a row, which gives it room and takes it back. */
@Composable
fun ComingBeside(visible: Boolean, modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable () -> Unit) {
    val motion = LocalEffects.current.motion
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (motion) expandHorizontally(CasaMotion.rowMakesRoom, Alignment.Start) + fadeIn(CasaMotion.pageFades) else fadeIn(CasaMotion.pageOnlyComes),
        exit = if (motion) shrinkHorizontally(CasaMotion.rowMakesRoom, Alignment.Start) + fadeOut(CasaMotion.pageFades) else ExitTransition.None,
        label = "comingBeside",
    ) { ComingPlace(Modifier.padding(start = gap), leaves = !visible, content = content) }
}

/* The rows of a column. One that is gone from `rows` stays as it last was until it has left, and one whose place among the
   others changes goes there. `rowModifier` is for the place a row takes among the others, which the row itself does not know. */
@Composable
fun <T> ComingRows(rows: List<T>, key: (T) -> Any, gap: Dp, rowModifier: @Composable () -> Modifier = { Modifier }, row: @Composable (T) -> Unit) {
    val (comes, goes) = rowChange(LocalEffects.current.motion && !LocalPanelComes.current)
    val now = rows.map(key)
    val order = rememberRowOrder(now)
    var held by remember { mutableStateOf(rows) }
    var started by remember { mutableStateOf(false) }
    val listed = withLeaving(held, inOrderOf(order.keys, rows, key), key)
    SideEffect {
        held = listed
        started = true
    }
    LookaheadScope {
        listed.forEach { item ->
            val id = key(item)
            key(id) {
                val shown = remember { MutableTransitionState(!started) }
                shown.targetState = id in now
                val moves = if (order.moving) Modifier.animateBounds(this@LookaheadScope, boundsTransform = { _, _ -> CasaMotion.rowBoundsMove }) else Modifier
                AnimatedVisibility(shown, rowModifier().then(moves), comes, goes, label = "comingRows") {
                    ComingPlace(Modifier.padding(top = gap), leaves = !shown.targetState, opens = shown.targetState && !shown.isIdle) { row(item) }
                }
                LaunchedEffect(shown.isIdle, shown.targetState) {
                    if (shown.isIdle && !shown.targetState) held = held.filterNot { key(it) == id }
                }
            }
        }
    }
}

private class RowOrder(keys: List<Any>) {
    var keys by mutableStateOf(keys)
    var moving by mutableStateOf(false)
}

/* The platform's animated bounds hold a row where it will be once its neighbors have opened or closed, and not where they push
   it meanwhile. So the rows have them only while the order changes: from a frame before, for the places they set out from. */
@Composable
private fun rememberRowOrder(now: List<Any>): RowOrder {
    val order = remember { RowOrder(now) }
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    LaunchedEffect(now) {
        if (motion && now != inOrderOf(order.keys, now) { it }) {
            order.moving = true
            repeat(2) { withFrameNanos {} }
        }
        order.keys = now
        if (!order.moving) return@LaunchedEffect
        animate(0f, 1f, animationSpec = CasaMotion.pageFades) { _, _ -> }
        order.moving = false
    }
    return order
}

/* `rows`, with those that `order` knows in its order, on the places that such rows have. */
internal fun <T> inOrderOf(order: List<Any>, rows: List<T>, key: (T) -> Any): List<T> {
    val known = rows.filter { key(it) in order }.sortedBy { order.indexOf(key(it)) }.iterator()
    return rows.map { if (key(it) in order) known.next() else it }
}

@Composable
private fun ComingPlace(modifier: Modifier, leaves: Boolean, opens: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLeaves provides (leaves || LocalLeaves.current), LocalOpens provides (opens || LocalOpens.current)) { Box(modifier) { content() } }
}

/* What was in `before` and is not in `now` any more stays behind the row it stood under. */
internal fun <T> withLeaving(before: List<T>, now: List<T>, key: (T) -> Any): List<T> = before.foldIndexed(now) { index, rows, row ->
    if (rows.any { key(it) == key(row) }) return@foldIndexed rows
    val at = if (index == 0) 0 else rows.indexOfFirst { key(it) == key(before[index - 1]) } + 1
    rows.take(at) + row + rows.drop(at)
}

/* The last value there was, for what still shows it while it leaves. */
@Composable
fun <T : Any> lastOf(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}

/* The same for a row of a list, which moves its rows itself. */
@Composable
fun Modifier.comesInto(list: LazyItemScope): Modifier {
    val motion = LocalEffects.current.motion
    return with(list) {
        if (motion) {
            this@comesInto.animateItem(fadeInSpec = CasaMotion.pageFades, placementSpec = CasaMotion.rowMoves, fadeOutSpec = CasaMotion.pageFades)
        } else {
            this@comesInto.animateItem(fadeInSpec = CasaMotion.pageOnlyComes, placementSpec = null, fadeOutSpec = null)
        }
    }
}

private fun rowChange(motion: Boolean): Pair<EnterTransition, ExitTransition> =
    if (!motion) {
        fadeIn(CasaMotion.pageOnlyComes) to ExitTransition.None
    } else {
        expandVertically(CasaMotion.rowMakesRoom, Alignment.Top) + fadeIn(CasaMotion.pageFades) to
            shrinkVertically(CasaMotion.rowMakesRoom, Alignment.Top) + fadeOut(CasaMotion.pageFades)
    }
