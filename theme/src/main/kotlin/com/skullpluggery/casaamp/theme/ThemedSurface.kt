package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.Themes
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val blurRadius = 24.dp
private const val BLUR_INPUT_SCALE = 0.5f

/* PANEL: side panels and the rail's open pane. BAR: the mini-player, which sits over the backdrop only, so
   blurring it would soften an already soft image. CONTROL: the backing of a now-playing button; with tonal
   surfaces it draws nothing, because the filled button is the whole control. */
enum class SurfaceKind { PANEL, BAR, CONTROL }

/* `fill` is what shows when there is no blur. */
@Immutable
internal data class SurfaceLook(val fill: Color, val edge: Color, val blur: Boolean) {
    companion object {
        val None = SurfaceLook(fill = Color.Transparent, edge = Color.Transparent, blur = false)
    }
}

internal fun surfaceLook(style: SurfaceStyle, kind: SurfaceKind, colors: CasaColors, blurAllowed: Boolean): SurfaceLook =
    when (style) {
        SurfaceStyle.GLASS -> when (kind) {
            SurfaceKind.PANEL -> SurfaceLook(fill = colors.surface, edge = colors.outline, blur = blurAllowed)
            SurfaceKind.BAR -> SurfaceLook(fill = colors.fill, edge = colors.outline, blur = false)
            SurfaceKind.CONTROL -> SurfaceLook(fill = colors.controlFill, edge = colors.outline, blur = false)
        }
        SurfaceStyle.TONAL -> when (kind) {
            SurfaceKind.PANEL -> SurfaceLook(fill = colors.surface, edge = colors.outline, blur = false)
            SurfaceKind.BAR -> SurfaceLook(fill = colors.fill, edge = colors.outline, blur = false)
            SurfaceKind.CONTROL -> SurfaceLook.None
        }
    }

@Composable
@ReadOnlyComposable
private fun defaultShape(kind: SurfaceKind): Shape = when (kind) {
    SurfaceKind.PANEL -> CasaTheme.shapes.panel
    SurfaceKind.BAR -> CasaTheme.shapes.card
    SurfaceKind.CONTROL -> CasaTheme.shapes.pill
}

/* A surface behind `content`, drawn as the theme says for its kind: glass blurs the backdrop under a dark
   tint (panels only, where effects allow) or falls back to an opaque fill, so nothing behind shows through;
   tonal is a solid fill. The blur samples the backdrop at half resolution. Focus stays with the caller. */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun ThemedSurface(
    kind: SurfaceKind,
    modifier: Modifier = Modifier,
    shape: Shape = defaultShape(kind),
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = CasaTheme.colors
    val look = surfaceLook(CasaTheme.spec.surface, kind, colors, LocalEffects.current.blur)
    val source = LocalBackdropSource.current
    val tint = colors.panelTint
    val style = remember(tint) { HazeStyle(tint = HazeTint(tint), blurRadius = blurRadius) }
    val surface = if (look.blur && source != null) {
        Modifier.clip(shape).hazeEffect(source, style) { inputScale = HazeInputScale.Fixed(BLUR_INPUT_SCALE) }
    } else {
        Modifier.background(look.fill, shape)
    }
    Box(modifier = modifier) {
        // A sibling, not a clip on the content: a focused control scales past the surface and its ring must not be cut.
        if (look != SurfaceLook.None) Box(modifier = Modifier.matchParentSize().then(surface).border(CasaSpace.hairline, look.edge, shape))
        content()
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemedSurfacePreview() {
    CasaThemePreview(Themes.default) {
        Box(modifier = Modifier.fillMaxSize()) {
            ThemedBackdrop(browsing = false, drifting = false)
            Row(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.weight(1f))
                ThemedSurface(SurfaceKind.PANEL, modifier = Modifier.weight(0.7f).padding(vertical = CasaSpace.edgeVertical)) {
                    BasicText(
                        text = "Panel",
                        style = CasaType.screenTitle.copy(color = CasaTheme.colors.text),
                        modifier = Modifier.align(Alignment.TopStart).padding(CasaSpace.large),
                    )
                }
            }
        }
    }
}

