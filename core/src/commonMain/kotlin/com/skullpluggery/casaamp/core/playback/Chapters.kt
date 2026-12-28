package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.Chapter
import kotlin.math.ceil

/* The server starts a chapter in whole seconds and half a second early, which is still the end of the one before. */
private const val STARTS_EARLY = 1.5

/* From here on in a chapter, Previous starts it again, as the server does with a track. */
private const val RESTART_SECONDS = 5

internal fun List<Chapter>.at(position: Double): Chapter? = lastOrNull { it.start <= position + STARTS_EARLY }

/* Where a step from `position` lands, in whole seconds as a seek takes; null in the last chapter. */
internal fun List<Chapter>.nextStart(position: Double): Int? =
    firstOrNull { it.start > position + STARTS_EARLY }?.let { ceil(it.start).toInt() }

/* An item without chapters is one chapter. Null where only the item before is left. */
internal fun List<Chapter>.previousStart(position: Double): Int? {
    val starts = (listOf(0.0) + map { it.start }).distinct().filter { it <= position + STARTS_EARLY }
    val start = if (position - starts.last() >= RESTART_SECONDS) starts.last() else starts.dropLast(1).lastOrNull()
    return start?.let { ceil(it).toInt() }
}
