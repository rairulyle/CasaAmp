package com.skullpluggery.casaamp.core.theme

object Themes {
    /* Its fallback is Material 3's baseline seed. */
    val dynamic = ThemeSpec(
        fallbackSeed = 0xFF6750A4.toInt(),
        shapes = ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28),
    )
}
