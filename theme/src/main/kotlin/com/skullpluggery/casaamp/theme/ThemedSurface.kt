package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.skullpluggery.casaamp.core.theme.Themes

/* A corner is never larger than the gap beside it, so a panel that slides to the window's edge arrives there square. */
fun panelCorner(corner: Float, gap: Float): Float = gap.coerceIn(0f, corner)

/* The hairline tells a panel from what is beside it, and goes with the corners. */
internal fun edgeShown(gap: Float, corner: Float): Float = (gap / corner.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal class PanelShape(private val rounded: RoundedCornerShape, private val gap: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val (top, bottom) = listOf(rounded.topStart, rounded.bottomStart).map { CornerSize(panelCorner(it.toPx(size, density), gap())) }
        return rounded.copy(topStart = top, bottomStart = bottom).createOutline(size, layoutDirection, density)
    }
}

/* A panel behind `content`: the palette's surface with a hairline edge. Focus stays with the caller. `gap` is how many pixels
   of the window show beside the panel's start edge, read as it is drawn. */
@Composable
fun ThemedSurface(modifier: Modifier = Modifier, gap: () -> Float = { Float.POSITIVE_INFINITY }, content: @Composable BoxScope.() -> Unit) {
    val colors = CasaTheme.colors
    val rounded = CasaTheme.shapes.panel
    val shape = remember(rounded, gap) { PanelShape(rounded, gap) }
    Box(modifier = modifier) {
        // A sibling, not a clip on the content: a focused control scales past the surface and its ring must not be cut.
        Box(modifier = Modifier.matchParentSize().background(colors.surface, shape))
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = edgeShown(gap(), rounded.topStart.toPx(size, this)) }
                .border(CasaSpace.hairline, colors.outline, shape),
        )
        content()
    }
}

/* Lets content fade into what is behind it without an offscreen layer: `draw` draws the content (and may clip
   it), then paints with `fadeBand` what is behind this element (the backdrop, or the panel it sits on when
   `inPanel`) over bands of it. Painted over the content, a band looks as if the content itself had faded. */
fun Modifier.fadingIntoBackground(inPanel: Boolean = false, draw: FadeScope.() -> Unit): Modifier = this then FadeElement(inPanel, draw)

interface FadeScope : ContentDrawScope {
    /* What is behind, over the rows from `top` to `bottom`, its opacity going from `topAlpha` to `bottomAlpha`. */
    fun fadeBand(top: Float, bottom: Float, topAlpha: Float, bottomAlpha: Float)

    /* The same over the columns from `left` to `right`. */
    fun fadeSide(left: Float, right: Float, leftAlpha: Float, rightAlpha: Float)
}

private data class FadeElement(val inPanel: Boolean, val block: FadeScope.() -> Unit) : ModifierNodeElement<FadeNode>() {
    override fun create() = FadeNode(inPanel, block)

    override fun update(node: FadeNode) {
        node.inPanel = inPanel
        node.block = block
        node.invalidateDraw()
    }
}

/* The backdrop is painted as it shows where this element is, so it lines up with the one behind it pixel for pixel. It
   draws again when the element moves. */
private class FadeNode(var inPanel: Boolean, var block: FadeScope.() -> Unit) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var position = Offset.Unspecified

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val now = coordinates.positionInRoot()
        if (now != position) {
            position = now
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        block(Bands(this))
    }

    private inner class Bands(scope: ContentDrawScope) : FadeScope, ContentDrawScope by scope {
        override fun fadeBand(top: Float, bottom: Float, topAlpha: Float, bottomAlpha: Float) {
            if (bottom > top) fade(Rect(0f, top, size.width, bottom), Offset(0f, top), Offset(0f, bottom), topAlpha, bottomAlpha)
        }

        override fun fadeSide(left: Float, right: Float, leftAlpha: Float, rightAlpha: Float) {
            if (right > left) fade(Rect(left, 0f, right, size.height), Offset(left, 0f), Offset(right, 0f), leftAlpha, rightAlpha)
        }

        private fun fade(band: Rect, from: Offset, to: Offset, fromAlpha: Float, toAlpha: Float) {
            if (inPanel) {
                val fill = currentValueOf(LocalCasaColors).surface
                val brush = Brush.linearGradient(listOf(fill.copy(alpha = fromAlpha), fill.copy(alpha = toAlpha)), start = from, end = to)
                drawRect(brush, topLeft = band.topLeft, size = band.size)
            } else {
                val mask = LinearGradientShader(from, to, listOf(Color.Black.copy(alpha = fromAlpha), Color.Black.copy(alpha = toAlpha)))
                val state = currentValueOf(LocalBackdrop)
                paintBackdrop(state, requireLayoutCoordinates().positionInRoot() - state.origin, band, mask)
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemedSurfacePreview() {
    CasaThemePreview(Themes.dynamic) {
        Box(modifier = Modifier.fillMaxSize()) {
            ThemedBackdrop()
            Row(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.weight(1f))
                ThemedSurface(modifier = Modifier.weight(0.7f).padding(vertical = CasaSpace.edgeVertical)) {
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
