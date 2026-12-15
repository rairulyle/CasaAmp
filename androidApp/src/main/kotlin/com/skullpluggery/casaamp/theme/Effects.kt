package com.skullpluggery.casaamp.theme

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/* The viewer's override for a slow device, on top of any theme: blur needs Android 12, and "reduce
   effects" turns off blur and motion. */
@Immutable
data class Effects(val blur: Boolean, val motion: Boolean)

internal fun effectsFor(sdkInt: Int, reduceEffects: Boolean) = Effects(
    blur = sdkInt >= Build.VERSION_CODES.S && !reduceEffects,
    motion = !reduceEffects,
)

val LocalEffects = staticCompositionLocalOf { Effects(blur = false, motion = true) }
