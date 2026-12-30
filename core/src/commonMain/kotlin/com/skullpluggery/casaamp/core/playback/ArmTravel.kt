package com.skullpluggery.casaamp.core.playback

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sqrt

/* How a turntable's arm and a place in the track go together, both ways. The stylus is `reach` from the arm's pivot, which
   is `toSpindle` from the record's middle; the track runs from `first` to `last` from there, all in the same unit. A turn is
   the angle at the pivot, in degrees, from the record's middle to the stylus. */
class ArmTravel(private val reach: Float, private val toSpindle: Float, private val first: Float, private val last: Float) {
    fun turnAt(progress: Float): Float {
        val radius = first + (last - first) * progress.coerceIn(0f, 1f)
        val cosine = (reach * reach + toSpindle * toSpindle - radius * radius) / (2 * reach * toSpindle)
        return acos(cosine.coerceIn(-1f, 1f)) * DEGREES
    }

    fun progressAt(turn: Float): Float {
        val radius = sqrt((reach * reach + toSpindle * toSpindle - 2 * reach * toSpindle * cos(turn / DEGREES)).coerceAtLeast(0f))
        return ((radius - first) / (last - first)).coerceIn(0f, 1f)
    }

    private companion object {
        const val DEGREES = (180 / PI).toFloat()
    }
}
