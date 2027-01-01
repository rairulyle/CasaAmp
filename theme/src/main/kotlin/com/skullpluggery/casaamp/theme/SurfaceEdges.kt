package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates

/* The soft outline of a sheet, which takes no border of its own. It is drawn from what is in the sheet, whose `top` is how far
   down its window that begins, and the sheet's shape cuts it off below. */
@Composable
fun Modifier.sheetEdge(top: () -> Float): Modifier {
    val color = SoftOutline.color(CasaTheme.colors.text)
    val shape = CasaTheme.shapes.sheet
    val inside = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { inside[0] = it }.drawBehind {
        val line = SoftOutline.width.toPx()
        val above = (inside[0] ?: return@drawBehind).positionInRoot().y - top()
        val edge = shape.createOutline(Size(size.width - line, above + size.height + size.width), layoutDirection, this)
        translate(line / 2, line / 2 - above) { drawOutline(edge, color, style = Stroke(line)) }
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
