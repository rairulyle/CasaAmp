package com.skullpluggery.casaamp.ui.tv.panels

import kotlin.math.roundToInt

/* As often, and by as much, as a held volume key. */
internal const val LEVEL_CHANGE_MILLIS = 150L
private const val MOST_AT_ONCE = 5

/* What one drag may add in all: louder than that takes another. */
internal const val MOST_PER_DRAG = 15
private const val WHOLE_RANGE = 100

/* What a tap at `place` of the bar's length, from 0 to 1, changes a level by. Louder by no more than one drag may add. */
internal fun levelTap(from: Int, place: Float): Int? =
    ((place.coerceIn(0f, 1f) * WHOLE_RANGE).roundToInt() - from).coerceAtMost(MOST_PER_DRAG).takeIf { it != 0 }

/* What to change a level by as a finger moves along its bar, whose length is the whole range. Down it follows the finger.
   Up it goes only as fast as with a held key and by MOST_PER_DRAG at most, and what the finger does beyond that is not
   made up for later: no swipe makes a speaker loud. */
internal class LevelDrag(from: Int) {
    private val highest = (from + MOST_PER_DRAG).coerceAtMost(WHOLE_RANGE)
    private var level = from
    private var pending = 0f
    private var changedAt: Long? = null

    fun move(by: Float, at: Long): Int? {
        pending += by * WHOLE_RANGE
        if (changedAt?.let { at - it < LEVEL_CHANGE_MILLIS } == true) {
            pending = pending.coerceAtMost(MOST_AT_ONCE.toFloat())
            return null
        }
        return change()?.also { changedAt = at }
    }

    /* What was held back is made up for only if it is quieter. */
    fun end(): Int? = if (pending < 0) change() else null

    private fun change(): Int? {
        val wanted = pending.roundToInt()
        if (wanted == 0) return null
        val by = (level + wanted.coerceAtMost(MOST_AT_ONCE)).coerceIn(0, maxOf(highest, level)) - level
        pending = if (by == wanted) pending - wanted else 0f
        level += by
        return by.takeIf { it != 0 }
    }
}
