package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/* The viewer's override for a slow device, on top of any theme: "reduce effects" stops everything that moves
   by itself. */
@Immutable
data class Effects(val motion: Boolean) {
    internal fun movesWhile(on: Boolean): Boolean = on && motion
}

internal fun effectsFor(reduceEffects: Boolean) = Effects(motion = !reduceEffects)

val LocalEffects = staticCompositionLocalOf { Effects(motion = true) }
