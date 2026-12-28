package com.skullpluggery.casaamp.core.speech

private const val ABOVE_QUIET_DB = 3f

/** Tells a voice from the room by the quietest level so far: recognisers report levels in silence too, each on a scale of its own. */
class SoundLevel {
    private var quietest = Float.POSITIVE_INFINITY

    fun isSound(level: Float): Boolean {
        quietest = minOf(quietest, level)
        return level - quietest >= ABOVE_QUIET_DB
    }
}
