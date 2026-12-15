package com.skullpluggery.casaamp.theme

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.skullpluggery.casaamp.core.theme.SurfaceStyle

/* The viewer's override for a slow device, on top of any theme: blur needs Android 12, and "reduce
   effects" turns off blur and motion. */
@Immutable
data class Effects(val blur: Boolean, val motion: Boolean)

internal fun effectsFor(sdkInt: Int, reduceEffects: Boolean) = Effects(
    blur = sdkInt >= Build.VERSION_CODES.S && !reduceEffects,
    motion = !reduceEffects,
)

/* Only glass surfaces blur, so only under them is the backdrop recorded as a blur source. */
internal fun recordsBackdrop(surface: SurfaceStyle, effects: Effects) = surface == SurfaceStyle.GLASS && effects.blur

val LocalEffects = staticCompositionLocalOf { Effects(blur = false, motion = true) }
