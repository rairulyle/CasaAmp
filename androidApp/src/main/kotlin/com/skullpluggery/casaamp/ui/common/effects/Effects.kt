package com.skullpluggery.casaamp.ui.common.effects

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

@Immutable
data class Effects(val blur: Boolean, val motion: Boolean)

fun effectsFor(sdkInt: Int, reduceEffects: Boolean) = Effects(
    blur = sdkInt >= Build.VERSION_CODES.S && !reduceEffects,
    motion = !reduceEffects,
)

val LocalEffects = staticCompositionLocalOf { Effects(blur = false, motion = true) }
