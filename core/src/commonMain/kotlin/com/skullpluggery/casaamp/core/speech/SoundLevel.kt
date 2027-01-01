package com.skullpluggery.casaamp.core.speech

private const val ABOVE_QUIET_DB = 3f
private const val LOUD_DB = 10f

/** Tells a voice from the room by the quietest level so far: recognisers report levels in silence too, each on a scale of its own. */
class SoundLevel {
    private var quietest = Float.POSITIVE_INFINITY

    fun isSound(level: Float): Boolean = aboveQuiet(level) >= ABOVE_QUIET_DB

    /** From 0, as quiet as the room, to 1, a clear voice. */
    fun loudness(level: Float): Float = (aboveQuiet(level) / LOUD_DB).coerceIn(0f, 1f)

    private fun aboveQuiet(level: Float): Float {
        quietest = minOf(quietest, level)
        return level - quietest
    }
}
