package com.skullpluggery.casaamp.core.theme

/* A theme is data, and the `theme` module turns it into Compose. Its colours are taken from the artwork in view;
   `fallbackSeed` stands in for artwork that is missing or not read yet. */
data class ThemeSpec(val fallbackSeed: Int, val shapes: ThemeShapes)

/* Colours as ARGB. */
data class ThemeColors(
    val background: Int,
    val surface: Int,
    val surfaceFocused: Int,
    val text: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val accent: Int,
    val focus: Int,
    val outline: Int,
    val track: Int,
    val error: Int,
    val scrim: Int,
)

data class ThemeShapes(val cardDp: Int, val artDp: Int, val panelDp: Int)
