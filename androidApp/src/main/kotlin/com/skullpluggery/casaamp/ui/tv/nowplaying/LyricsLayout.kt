package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.math.abs

internal const val NO_LINE = -1

internal enum class LineLook { Current, Near, Far, Hidden }

/* Where each line sits in the lines' column, measured once at the current line's size. */
internal class Slots(val tops: IntArray, val heights: IntArray, val gap: Int) {
    val bottom: Int get() = if (tops.isEmpty()) 0 else tops.last() + heights.last()

    /* Before the first line, the centre is a slot like the first one, just above it. */
    fun centreOf(index: Int): Int =
        if (index < 0) tops[0] - gap - heights[0] / 2 else tops[index] + heights[index] / 2

    override fun equals(other: Any?) = other is Slots &&
        tops.contentEquals(other.tops) && heights.contentEquals(other.heights) && gap == other.gap

    override fun hashCode() = 31 * tops.contentHashCode() + heights.contentHashCode()
}

/* The lines' column moved by `offset`, and the lines that show there. */
internal data class PaneTarget(val offset: Int, val window: IntRange)

internal fun lineLook(index: Int, current: Int, window: IntRange): LineLook = when {
    index !in window -> LineLook.Hidden
    index == current -> LineLook.Current
    abs(index - current) == 1 -> LineLook.Near
    else -> LineLook.Far
}

internal fun plainLook(index: Int, window: IntRange): LineLook = if (index in window) LineLook.Near else LineLook.Hidden

/* Only whole lines show: a line cut by the edge of the space, or by the side buttons, is hidden instead.
   Every line but the current one is drawn at `shrink` of its slot, about the slot's centre. */
internal fun visibleWindow(slots: Slots, offset: Int, viewTop: Int, viewBottom: Int, current: Int = NO_LINE, shrink: Float = 1f): IntRange {
    val inside = slots.tops.indices.filter {
        val half = slots.heights[it] * (if (it == current) 1f else shrink) / 2
        val centre = slots.tops[it] + slots.heights[it] / 2f + offset
        centre - half >= viewTop && centre + half <= viewBottom
    }
    return if (inside.isEmpty()) IntRange.EMPTY else inside.first()..inside.last()
}

/* The current line at the vertical centre of the space. If it does not fit there whole, nothing shows. */
internal fun syncedTarget(slots: Slots, current: Int, viewTop: Int, viewBottom: Int, shrink: Float = 1f): PaneTarget {
    val offset = (viewTop + viewBottom) / 2 - slots.centreOf(current)
    val window = visibleWindow(slots, offset, viewTop, viewBottom, current, shrink)
    return PaneTarget(offset, if (current == NO_LINE || current in window) window else IntRange.EMPTY)
}

/* Plain lyrics have no timing, so the text moves through the space as the track plays: the first line
   at the top when it starts, the last at the bottom when it ends, in steps of whole lines. Text that fits
   stays centred. */
internal fun plainTarget(slots: Slots, progress: Float, viewTop: Int, viewBottom: Int): PaneTarget {
    val range = slots.bottom - (viewBottom - viewTop)
    val offset = if (range <= 0) {
        viewTop - range / 2
    } else {
        val wanted = progress * range
        val step = if (wanted >= range) range else slots.tops.last { it <= wanted }
        viewTop - step
    }
    return PaneTarget(offset, visibleWindow(slots, offset, viewTop, viewBottom))
}

internal fun trackFraction(position: Double, duration: Int?): Float =
    if (duration == null || duration <= 0) 0f else (position / duration).toFloat().coerceIn(0f, 1f)
