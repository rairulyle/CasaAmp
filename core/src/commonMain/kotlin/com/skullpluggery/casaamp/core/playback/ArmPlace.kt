package com.skullpluggery.casaamp.core.playback

/* Where a turntable's arm is. The record stops as soon as nothing is heard, but the server takes about a second to start
   each track, and an arm that went to its rest and back on every skip would never be still: a start that does not show yet
   leaves it `AS_IT_WAS`. */
enum class ArmPlace {
    ON_RECORD, AT_REST, AS_IT_WAS;

    fun onRecord(before: Boolean): Boolean = when (this) {
        ON_RECORD -> true
        AT_REST -> false
        AS_IT_WAS -> before
    }
}

val NowPlaying.armPlace: ArmPlace
    get() = when {
        isHeard -> ArmPlace.ON_RECORD
        isStarting && !showsStarting -> ArmPlace.AS_IT_WAS
        else -> ArmPlace.AT_REST
    }
