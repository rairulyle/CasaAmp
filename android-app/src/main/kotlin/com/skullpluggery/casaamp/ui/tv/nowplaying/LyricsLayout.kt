package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.input.key.Key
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

/* Only whole lines show: a line cut by the edge of the space is hidden instead.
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

/* The current line at the vertical centre of the space. If it does not fit there whole, nothing shows. What else stands
   in the space takes `topTaken` of it: the lines it would cover hide, and the current line moves only if it is one of
   them. That line then shows even cut at the bottom, for someone is using it. */
internal fun syncedTarget(slots: Slots, current: Int, viewTop: Int, viewBottom: Int, shrink: Float = 1f, topTaken: Int = 0): PaneTarget {
    val clearTop = viewTop + topTaken
    val centred = (viewTop + viewBottom) / 2 - slots.centreOf(current)
    val offset = if (topTaken == 0 || current == NO_LINE) centred else maxOf(centred, clearTop - slots.tops[current])
    val window = visibleWindow(slots, offset, clearTop, viewBottom, current, shrink)
    return PaneTarget(
        offset,
        when {
            current == NO_LINE || current in window -> window
            topTaken > 0 -> current..current
            else -> IntRange.EMPTY
        },
    )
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

/* How strongly the lyrics show. While the controls show, lyrics under them (vinyl) make way and lyrics beside them
   (cover) stay where they are, dimmed. With focus they show in full. */
internal fun lyricsAlpha(arrangement: LyricsArrangement, controlsShown: Boolean, focused: Boolean = false): Float =
    if (controlsShown && !focused) arrangement.alphaWithControls else 1f

internal fun timingShows(arrangement: LyricsArrangement, controlsShown: Boolean, focused: Boolean, touched: Boolean): Boolean =
    (focused || touched) && lyricsAlpha(arrangement, controlsShown, focused) > 0f

internal fun sideButtonsShow(arrangement: LyricsArrangement, controlsShown: Boolean, lyricsFocused: Boolean): Boolean =
    controlsShown && !(lyricsFocused && arrangement == LyricsArrangement.UnderControls)

internal enum class LyricsKey { PreviousLine, NextLine, Seek, Timing }

/* What a key does while the lines have focus; null leaves it to the focus search. */
internal fun lyricsKeyOf(key: Key, canSeek: Boolean): LyricsKey? = when (key) {
    Key.DirectionRight -> LyricsKey.Timing
    Key.DirectionUp -> LyricsKey.PreviousLine.takeIf { canSeek }
    Key.DirectionDown -> LyricsKey.NextLine.takeIf { canSeek }
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> LyricsKey.Seek.takeIf { canSeek }
    else -> null
}

internal fun movedLine(from: Int, by: Int, count: Int): Int = (from + by).coerceIn(0, count - 1)

internal fun trackFraction(position: Double, duration: Int?): Float =
    if (duration == null || duration <= 0) 0f else (position / duration).toFloat().coerceIn(0f, 1f)
