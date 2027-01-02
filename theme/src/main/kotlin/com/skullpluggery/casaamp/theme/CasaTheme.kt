package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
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
    val sheet: RoundedCornerShape,
    val pill: RoundedCornerShape,
    val bar: RoundedCornerShape,
    val inBar: RoundedCornerShape,
)

/* What the bars keep free around what stands in them. */
val BarInset = CasaSpace.small

/* The corner of what stands `inset` inside a corner of `outer`, so that the two curves run parallel. */
internal fun nestedCorner(outer: Dp, inset: Dp): Dp = (outer - inset).coerceAtLeast(0.dp)

/* `thumb` is for the small artwork inside a row or the compact player: half the row's corner, so the two curves run
   parallel, and a cover that small keeps its corners. The bars have the corner of every card and panel row; `inBar` is for
   what stands in them, the cover too, whose corner is never larger than a row's. */
internal fun casaShapes(shapes: ThemeShapes) = CasaShapes(
    card = RoundedCornerShape(shapes.cardDp.dp),
    thumb = RoundedCornerShape((shapes.cardDp / 2).dp),
    art = RoundedCornerShape(shapes.artDp.dp),
    sheet = RoundedCornerShape(topStart = shapes.panelDp.dp, topEnd = shapes.panelDp.dp),
    pill = CircleShape,
    bar = RoundedCornerShape(shapes.cardDp.dp),
    inBar = RoundedCornerShape(minOf(nestedCorner(shapes.cardDp.dp, BarInset), (shapes.cardDp / 2).dp)),
)

@Immutable
internal class ThemeLook(val spec: ThemeSpec) {
    val shapes = casaShapes(spec.shapes)
}

internal fun themeColors(spec: ThemeSpec, fromArtwork: ThemeColors?, source: ColorSource = ColorSource.DYNAMIC): CasaColors = when (source) {
    ColorSource.DYNAMIC -> casaColors(fromArtwork ?: artworkPalette(spec.fallbackSeed))
    ColorSource.OLED_BLACK -> oledBlackColors
}

/* Apart, so a palette that changes with the track recomposes only what reads colours. */
internal val LocalThemeLook = compositionLocalOf { ThemeLook(Themes.dynamic) }
private val LocalColorSource = staticCompositionLocalOf { ColorSource.DYNAMIC }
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
        LocalColorSource provides colorSource,
        LocalCasaColors provides colors,
        LocalBackdrop provides remember { BackdropState() },
        LocalStatusBarGround provides remember { StatusBarGround() },
        content = content,
    )
}

/* What is under it takes its colors from another artwork than the screen: the compact player from the music, wherever its
   user is. With `asScreen` it has the screen's all the same, and keeps its state when that changes. */
@Composable
fun ArtworkColors(artUrl: String?, asScreen: Boolean = false, content: @Composable () -> Unit) {
    val own = rememberColors(rememberArtwork(artUrl))
    CompositionLocalProvider(LocalCasaColors provides if (asScreen) CasaTheme.colors else own, content = content)
}

@Composable
internal fun rememberColors(artwork: ArtworkStatus): CasaColors {
    val spec = CasaTheme.spec
    val source = LocalColorSource.current
    val fromArtwork = artworkColors(artwork)
    return remember(spec, fromArtwork, source) { themeColors(spec, fromArtwork, source) }
}

object CasaTheme {
    val spec: ThemeSpec
        @Composable @ReadOnlyComposable get() = LocalThemeLook.current.spec

    val colors: CasaColors
        @Composable @ReadOnlyComposable get() = LocalCasaColors.current

    val shapes: CasaShapes
        @Composable @ReadOnlyComposable get() = LocalThemeLook.current.shapes
}
