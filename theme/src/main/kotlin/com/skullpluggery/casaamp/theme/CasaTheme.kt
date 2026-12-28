package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.ThemeShapes
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes

@Immutable
class CasaShapes internal constructor(
    val card: RoundedCornerShape,
    val thumb: RoundedCornerShape,
    val art: RoundedCornerShape,
    val panel: RoundedCornerShape,
    val pill: RoundedCornerShape,
)

/* `thumb` is for the small artwork inside a row or the compact player: half the row's corner, so the two curves run
   parallel, and a cover that small keeps its corners. */
internal fun casaShapes(shapes: ThemeShapes) = CasaShapes(
    card = RoundedCornerShape(shapes.cardDp.dp),
    thumb = RoundedCornerShape((shapes.cardDp / 2).dp),
    art = RoundedCornerShape(shapes.artDp.dp),
    panel = RoundedCornerShape(topStart = shapes.panelDp.dp, bottomStart = shapes.panelDp.dp),
    pill = CircleShape,
)

@Immutable
internal class ThemeLook(val spec: ThemeSpec) {
    val shapes = casaShapes(spec.shapes)
}

internal fun themeColors(spec: ThemeSpec, fromArtwork: ThemeColors?, source: ColorSource = ColorSource.DYNAMIC): CasaColors {
    val palette = fromArtwork ?: artworkPalette(spec.fallbackSeed)
    return when (source) {
        ColorSource.DYNAMIC -> casaColors(palette)
        ColorSource.OLED_BLACK -> oledBlackColors(palette.accent)
    }
}

/* Apart, so a palette that changes with the track recomposes only what reads colours. */
internal val LocalThemeLook = compositionLocalOf { ThemeLook(Themes.dynamic) }
internal val LocalCasaColors = compositionLocalOf { themeColors(Themes.dynamic, fromArtwork = null) }

/* Everything under it draws with `spec`. It loads the artwork of `artUrl` once per track for the text
   shade and the palette, and provides `LocalEffects`. Changing `spec` keeps
   that artwork and every state below. The palette changes once per track, in one step, when the new artwork is read: every colour reader recomposes then, so it is never animated. */
@Composable
fun CasaTheme(
    spec: ThemeSpec,
    artUrl: String?,
    reduceEffects: Boolean,
    colorSource: ColorSource = ColorSource.DYNAMIC,
    content: @Composable () -> Unit,
) {
    val effects = remember(reduceEffects) { effectsFor(reduceEffects) }
    val artwork = rememberArtwork(artUrl)
    val fromArtwork = artworkColors(artwork)
    val look = remember(spec) { ThemeLook(spec) }
    val colors = remember(spec, fromArtwork, colorSource) { themeColors(spec, fromArtwork, colorSource) }
    CompositionLocalProvider(
        LocalEffects provides effects,
        LocalThemeLook provides look,
        LocalCasaColors provides colors,
        LocalArtwork provides artwork,
        LocalBackdrop provides remember { BackdropState() },
        content = content,
    )
}

object CasaTheme {
    val spec: ThemeSpec
        @Composable @ReadOnlyComposable get() = LocalThemeLook.current.spec

    val colors: CasaColors
        @Composable @ReadOnlyComposable get() = LocalCasaColors.current

    val shapes: CasaShapes
        @Composable @ReadOnlyComposable get() = LocalThemeLook.current.shapes
}
