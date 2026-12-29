package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.math.ceil

private val menuGap = CasaSpace.small
private val columnLeast = 150.dp
private val columnMost = 260.dp

@Stable
internal class MoreMenu {
    var open by mutableStateOf(false)
        private set

    /* Where the open menu's chevron stands: where the player had it when the menu opened, although a toggle in the menu can
       resize the player behind it. Only another window moves it. */
    var anchor by mutableStateOf(NOWHERE)
        private set
    private var latest by mutableStateOf(NOWHERE)
    private var window: WindowLayout? = null
    val closesInPlace get() = anchor == latest
    val focus = FocusRequester()
    val firstFocus = FocusRequester()

    fun stands(chevron: DpRect, layout: WindowLayout) {
        val sameWindow = window?.let { it.width == layout.width && it.height == layout.height && it.hinge == layout.hinge } == true
        latest = chevron
        window = layout
        if (!sameWindow) anchor = chevron
    }

    fun show() {
        anchor = latest
        open = true
    }

    fun close() {
        open = false
    }

    private companion object {
        val NOWHERE = DpRect(0.dp, 0.dp, 0.dp, 0.dp)
    }
}

/* The open menu's list, in columns of `rows` with cells `cell` wide, and what closes it. `atLeft`: the circles stand at the left
   of their names. A list lower than its rows scrolls. */
internal data class MorePlace(val list: DpRect, val columns: Int, val rows: Int, val cell: Dp, val atLeft: Boolean, val close: DpRect) {
    /* By more than what adding up its edges loses: a list that scrolls by nothing would still keep every pull to itself. */
    val scrolls: Boolean get() = list.height < TouchTarget * rows - 0.5.dp
}

/* Above what opened it, or under it, whichever holds it in one column; else beside it, in as many columns as the height asks
   for. Never over what closes it, nor over a fold. `bar` is the system's at the bottom: the layout's own counts the lyrics'
   card too. Left and right are the window's, whatever the reading direction. */
internal fun morePlace(layout: WindowLayout, bar: Dp, anchor: DpRect, count: Int): MorePlace {
    val room = roomFor(layout, bar, anchor)
    val close = anchor.inside(room)
    val middle = (close.left + close.right) / 2
    val atLeft = middle < (room.left + room.right) / 2
    val whole = TouchTarget * count
    val above = close.top - menuGap - whole
    val below = close.bottom + menuGap
    if (above >= room.top || below + whole <= room.bottom) {
        val top = if (above >= room.top) above else below
        val left = if (atLeft) (middle - TouchTarget / 2).coerceAtLeast(room.left) else room.left
        val right = if (atLeft) room.right else (middle + TouchTarget / 2).coerceAtMost(room.right)
        return MorePlace(DpRect(left, top, right, top + whole), columns = 1, rows = count, cell = right - left, atLeft, close)
    }
    val left = if (atLeft) close.right + menuGap else room.left
    val right = if (atLeft) room.right else close.left - menuGap
    val fit = (room.height / TouchTarget).toInt().coerceAtLeast(1)
    val columns = ceil(count / fit.toFloat()).toInt().coerceIn(1, ((right - left) / columnLeast).toInt().coerceAtLeast(1))
    val rows = ceil(count / columns.toFloat()).toInt()
    val cell = ((right - left) / columns).let { if (columns > 1) it.coerceAtMost(columnMost) else it }.coerceAtLeast(0.dp)
    val height = (TouchTarget * rows).coerceAtMost(room.height)
    val top = ((close.top + close.bottom - height) / 2).coerceIn(room.top, room.bottom - height)
    val start = if (atLeft) left else right - cell * columns
    return MorePlace(DpRect(start, top, start + cell * columns, top + height), columns, rows, cell, atLeft, close)
}

private fun roomFor(layout: WindowLayout, bar: Dp, anchor: DpRect): DpRect {
    val whole = DpRect(layout.edges.start, layout.insets.top, layout.width - layout.edges.end, layout.height - bar)
    val hinge = layout.hinge ?: return whole
    val fold = (hinge.start + hinge.end) / 2
    return if (hinge.upright) {
        if ((anchor.left + anchor.right) / 2 < fold) whole.copy(right = hinge.start - menuGap) else whole.copy(left = hinge.end + menuGap)
    } else {
        if ((anchor.top + anchor.bottom) / 2 < fold) whole.copy(bottom = hinge.start - menuGap) else whole.copy(top = hinge.end + menuGap)
    }
}

/* A column that scrolls can have what opened the menu partly out of sight. */
private fun DpRect.inside(room: DpRect): DpRect {
    val x = left.coerceIn(room.left, (room.right - width).coerceAtLeast(room.left))
    val y = top.coerceIn(room.top, (room.bottom - height).coerceAtLeast(room.top))
    return DpRect(x, y, x + width, y + height)
}
