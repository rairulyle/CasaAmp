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

/* `seed` is the artwork's colour for a palette taken from the artwork, null for its fallback. */
@Immutable
internal class ThemeValues(val spec: ThemeSpec, seed: Int?) {
    val colors = casaColors(spec.paletteColors(seed), spec.surface)
    val shapes = casaShapes(spec.shapes)
}

private val LocalCasaTheme = compositionLocalOf { ThemeValues(Themes.default, seed = null) }

/* The one thing glass blurs: the backdrop, painted once behind every signed-in screen. Null when nothing blurs. */
internal val LocalBackdropSource = staticCompositionLocalOf<HazeState?> { null }

/* Everything under it draws with `spec`. It loads the artwork of `artUrl` once per track for the backdrop,
   the text shade and a palette taken from the artwork, and provides `LocalEffects`. Changing `spec` keeps
   that artwork and every state below. A palette from the artwork changes once per track, in one step,
   when the new artwork is read: every colour reader recomposes then, so it is never animated. */
@Composable
fun CasaTheme(spec: ThemeSpec, artUrl: String?, reduceEffects: Boolean, content: @Composable () -> Unit) {
    val effects = remember(reduceEffects) { effectsFor(Build.VERSION.SDK_INT, reduceEffects) }
    val artwork = rememberArtwork(artUrl)
    val seed = paletteSeed(spec.palette, artwork)
    val values = remember(spec, seed) { ThemeValues(spec, seed) }
    CompositionLocalProvider(
        LocalEffects provides effects,
        LocalCasaTheme provides values,
        LocalArtwork provides artwork,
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
