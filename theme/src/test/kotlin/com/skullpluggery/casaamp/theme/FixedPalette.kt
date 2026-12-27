package com.skullpluggery.casaamp.theme

import com.skullpluggery.casaamp.core.theme.ThemeColors

/* White text over black, for tests whose arithmetic needs known colours. */
internal val fixedPalette = ThemeColors(
    background = 0xFF0B0B0F.toInt(),
    surface = 0xFF17171D.toInt(),
    surfaceFocused = 0xFF3C3C41.toInt(),
    text = 0xFFFFFFFF.toInt(),
    textSecondary = 0xB3FFFFFF.toInt(),
    textTertiary = 0x73FFFFFF,
    accent = 0xFF5BD68A.toInt(),
    focus = 0xFFFFFFFF.toInt(),
    outline = 0x1FFFFFFF,
    track = 0x40FFFFFF,
    error = 0xFFFF8A80.toInt(),
    scrim = 0x8C000000.toInt(),
)
