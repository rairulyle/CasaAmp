package com.skullpluggery.casaamp.theme

import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.ThemeShapes
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState

@Immutable
class CasaShapes internal constructor(
    val card: RoundedCornerShape,
    val art: RoundedCornerShape,
    val panel: RoundedCornerShape,
    val pill: RoundedCornerShape,
)

internal fun casaShapes(shapes: ThemeShapes) = CasaShapes(
    card = RoundedCornerShape(shapes.cardDp.dp),
    art = RoundedCornerShape(shapes.artDp.dp),
    panel = RoundedCornerShape(topStart = shapes.panelDp.dp, bottomStart = shapes.panelDp.dp),
    pill = CircleShape,
)

/* A palette taken from the artwork has no colours of its own yet: it draws with the default theme's. */
internal fun ThemeSpec.paletteColors(): ThemeColors = when (val palette = palette) {
    is ThemePalette.Fixed -> palette.colors
    is ThemePalette.FromArtwork -> Themes.default.paletteColors()
}

@Immutable
internal class ThemeValues(val spec: ThemeSpec) {
    val colors = casaColors(spec.paletteColors(), spec.surface)
    val shapes = casaShapes(spec.shapes)
}

private val LocalCasaTheme = compositionLocalOf { ThemeValues(Themes.default) }

/* The one thing glass blurs: the backdrop, painted once behind every signed-in screen. Null when nothing blurs. */
internal val LocalBackdropSource = staticCompositionLocalOf<HazeState?> { null }

/* Everything under it draws with `spec`. It loads the artwork of `artUrl` once per track for the backdrop
   and the text shade, and provides `LocalEffects`. Changing `spec` keeps that artwork and every state
   below. */
@Composable
fun CasaTheme(spec: ThemeSpec, artUrl: String?, reduceEffects: Boolean, content: @Composable () -> Unit) {
    val effects = remember(reduceEffects) { effectsFor(Build.VERSION.SDK_INT, reduceEffects) }
    val values = remember(spec) { ThemeValues(spec) }
    CompositionLocalProvider(
        LocalEffects provides effects,
        LocalCasaTheme provides values,
        LocalArtwork provides rememberArtwork(artUrl),
        LocalBackdropSource provides if (recordsBackdrop(spec.surface, effects)) rememberHazeState(blurEnabled = true) else null,
        content = content,
    )
}

object CasaTheme {
    val spec: ThemeSpec
        @Composable @ReadOnlyComposable get() = LocalCasaTheme.current.spec

    val colors: CasaColors
        @Composable @ReadOnlyComposable get() = LocalCasaTheme.current.colors

    val shapes: CasaShapes
        @Composable @ReadOnlyComposable get() = LocalCasaTheme.current.shapes
}
