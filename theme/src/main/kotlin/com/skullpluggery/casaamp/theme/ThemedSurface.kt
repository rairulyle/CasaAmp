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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.Themes

/* PANEL: side panels and the rail's open pane. BAR: the mini-player, which sits over the backdrop only.
   CONTROL: the backing of a now-playing button; with tonal surfaces it draws nothing, because the filled
   button is the whole control. */
enum class SurfaceKind { PANEL, BAR, CONTROL }

/* `fill` over what is behind the surface, or, `frosted`, the backdrop as it shows behind the surface with
   `fill` as a tint over it: the backdrop is already soft, so that reads as frosted glass and hides whatever
   lies between the backdrop and the surface, as a blur would, for one draw. */
@Immutable
internal data class SurfaceLook(val fill: Color, val edge: Color, val frosted: Boolean) {
    companion object {
        val None = SurfaceLook(fill = Color.Transparent, edge = Color.Transparent, frosted = false)
    }
}

internal fun surfaceLook(style: SurfaceStyle, kind: SurfaceKind, colors: CasaColors): SurfaceLook =
    when (style) {
        SurfaceStyle.GLASS -> when (kind) {
            SurfaceKind.PANEL -> SurfaceLook(fill = colors.panelTint, edge = colors.outline, frosted = true)
            SurfaceKind.BAR -> SurfaceLook(fill = colors.fill, edge = colors.outline, frosted = false)
            SurfaceKind.CONTROL -> SurfaceLook(fill = colors.controlFill, edge = colors.outline, frosted = false)
        }
        SurfaceStyle.TONAL -> when (kind) {
            SurfaceKind.PANEL -> SurfaceLook(fill = colors.surface, edge = colors.outline, frosted = false)
            SurfaceKind.BAR -> SurfaceLook(fill = colors.fill, edge = colors.outline, frosted = false)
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

/* A surface behind `content`, drawn as the theme says for its kind: a glass panel is frosted, everything else
   a fill. Focus stays with the caller. */
@Composable
fun ThemedSurface(
    kind: SurfaceKind,
    modifier: Modifier = Modifier,
    shape: Shape = defaultShape(kind),
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = CasaTheme.colors
    val look = surfaceLook(CasaTheme.spec.surface, kind, colors)
    val surface = if (look.frosted) FrostedElement(shape, look.fill, fallback = colors.surface) else Modifier.background(look.fill, shape)
    Box(modifier = modifier) {
        // A sibling, not a clip on the content: a focused control scales past the surface and its ring must not be cut.
        if (look != SurfaceLook.None) Box(modifier = Modifier.matchParentSize().then(surface).border(CasaSpace.hairline, look.edge, shape))
        content()
    }
}

/* Paints the backdrop again as it shows where this element is, so it lines up with the backdrop behind it
   pixel for pixel. It draws again when the element moves. */
private abstract class BackdropPainterNode : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var position = Offset.Unspecified

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val now = coordinates.positionInRoot()
        if (now != position) {
            position = now
            invalidateDraw()
        }
    }

    protected fun DrawScope.paintBackdropHere(outline: Outline, mask: Shader? = null, filter: ColorFilter? = null): Boolean {
        val state = currentValueOf(LocalBackdrop)
        val origin = requireLayoutCoordinates().positionInRoot() - state.origin
        return paintBackdrop(state, currentValueOf(LocalThemeLook).spec.backdrop, origin, outline, mask, filter)
    }
}

private data class FrostedElement(val shape: Shape, val tint: Color, val fallback: Color) : ModifierNodeElement<FrostedNode>() {
    override fun create() = FrostedNode(shape, tint, fallback)

    override fun update(node: FrostedNode) {
        node.shape = shape
        node.tint = tint
        node.fallback = fallback
        node.invalidateDraw()
    }
}

/* With no backdrop painted yet, an opaque fill, so nothing behind shows through. */
private class FrostedNode(shape: Shape, tint: Color, var fallback: Color) : BackdropPainterNode() {
    var shape = shape
        set(value) {
            field = value
            outline = null
        }
    var tint = tint
        set(value) {
            field = value
            filter = tintOver(value)
        }
    private var filter = tintOver(tint)
    private var outline: Outline? = null
    private var outlineSize = Size.Unspecified

    override fun ContentDrawScope.draw() {
        if (outline == null || outlineSize != size) {
            outline = shape.createOutline(size, layoutDirection, this)
            outlineSize = size
        }
        val outline = outline!!
        if (!paintBackdropHere(outline, filter = filter)) drawOutline(outline, fallback)
        drawContent()
    }
}

/* Lets content fade into what is behind it without an offscreen layer: `draw` draws the content (and may clip
   it), then paints with `fadeBand` what is behind this element (the backdrop, or the panel it sits on when
   `inPanel`) over bands of it. Painted over the content, a band looks as if the content itself had faded. */
fun Modifier.fadingIntoBackground(inPanel: Boolean = false, draw: FadeScope.() -> Unit): Modifier = this then FadeElement(inPanel, draw)

interface FadeScope : ContentDrawScope {
    /* What is behind, over the rows from `top` to `bottom`, its opacity going from `topAlpha` to `bottomAlpha`. */
    fun fadeBand(top: Float, bottom: Float, topAlpha: Float, bottomAlpha: Float)
}

private data class FadeElement(val inPanel: Boolean, val block: FadeScope.() -> Unit) : ModifierNodeElement<FadeNode>() {
    override fun create() = FadeNode(inPanel, block)

    override fun update(node: FadeNode) {
        node.inPanel = inPanel
        node.block = block
        node.invalidateDraw()
    }
}

private class FadeNode(var inPanel: Boolean, var block: FadeScope.() -> Unit) : BackdropPainterNode() {
    override fun ContentDrawScope.draw() {
        block(Bands(this))
    }

    private inner class Bands(scope: ContentDrawScope) : FadeScope, ContentDrawScope by scope {
        override fun fadeBand(top: Float, bottom: Float, topAlpha: Float, bottomAlpha: Float) {
            if (bottom <= top) return
            val panel = if (inPanel) surfaceLook(currentValueOf(LocalThemeLook).spec.surface, SurfaceKind.PANEL, currentValueOf(LocalCasaColors)) else null
            if (panel == null || panel.frosted) {
                val mask = LinearGradientShader(Offset(0f, top), Offset(0f, bottom), listOf(Color.Black.copy(alpha = topAlpha), Color.Black.copy(alpha = bottomAlpha)))
                paintBackdropHere(Outline.Rectangle(Rect(0f, top, size.width, bottom)), mask, panel?.fill?.let(::tintOver))
            } else {
                val fill = panel.fill
                drawRect(
                    brush = Brush.verticalGradient(listOf(fill.copy(alpha = fill.alpha * topAlpha), fill.copy(alpha = fill.alpha * bottomAlpha)), startY = top, endY = bottom),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bottom - top),
                )
            }
        }
    }
}

private fun tintOver(tint: Color) = ColorFilter.tint(tint, BlendMode.SrcAtop)

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemedSurfacePreview() {
    CasaThemePreview(Themes.vinyl) {
        Box(modifier = Modifier.fillMaxSize()) {
            ThemedBackdrop(browsing = false)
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
