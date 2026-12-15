package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.math.abs
import kotlin.math.min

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
   Every line but the current one is drawn at `shrink` of its slot, pulled toward the current line. */
internal fun visibleWindow(slots: Slots, offset: Int, viewTop: Int, viewBottom: Int, current: Int = NO_LINE, shrink: Float = 1f): IntRange {
    val inside = slots.tops.indices.filter {
        val drawn = slots.heights[it] * (if (it == current) 1f else shrink)
        val top = slots.tops[it] + offset + (slots.heights[it] - drawn) * lineOrigin(it, current)
        top >= viewTop && top + drawn <= viewBottom
    }
    return if (inside.isEmpty()) IntRange.EMPTY else inside.first()..inside.last()
}

/* Where in its slot a shrunk line sits, as a fraction of the slot's height: lines above the current one at
   the bottom of theirs, lines below at the top, so the lines next to the current one stay close to it. */
internal fun lineOrigin(index: Int, current: Int): Float = when {
    index < current -> 1f
    index == current -> 0.5f
    else -> 0f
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

/* Lyrics that stand under the side buttons (vinyl) have no room beside them, so they hide while the buttons
   show; lyrics beside the buttons (cover) stay and keep to the space above them. */
internal fun lyricsShown(hidesWithControls: Boolean, controlsShown: Boolean): Boolean = !(hidesWithControls && controlsShown)

/* The bottom of the lyrics' space: the pane's own, or the top of the side buttons where that is higher. */
internal fun spaceBottom(height: Int, controlsTop: Int?): Int = controlsTop?.let { min(height, it) } ?: height

internal fun trackFraction(position: Double, duration: Int?): Float =
    if (duration == null || duration <= 0) 0f else (position / duration).toFloat().coerceIn(0f, 1f)
