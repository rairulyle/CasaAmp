package com.skullpluggery.casaamp.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import kotlin.math.roundToInt

/* Keeps one baked value per size and key; `bakes` counts how often it was made. */
internal class BakeCache<T : Any> {
    private var size: Size? = null
    private var key: Any? = null
    private var value: T? = null
    var bakes = 0
        private set

    fun get(size: Size, key: Any?, bake: () -> T): T {
        val kept = value
        if (kept != null && size == this.size && key == this.key) return kept
        return bake().also {
            value = it
            this.size = size
            this.key = key
            bakes++
        }
    }
}

/*
 * Draws once into an image of `region` (the whole size unless given) and then draws only that image. It is baked
 * again only when the size or `key` changes, never because the drawing lambda is a new instance after a
 * recomposition, so `key` must hold everything the drawing depends on. The drawing sees the whole size.
 */
internal fun Modifier.baked(key: Any?, alpha: Float = 1f, region: ((Size) -> Rect)? = null, draw: DrawScope.() -> Unit): Modifier =
    this then BakedElement(key, alpha, region, draw)

private class BakedElement(
    val key: Any?,
    val alpha: Float,
    val region: ((Size) -> Rect)?,
    val draw: DrawScope.() -> Unit,
) : ModifierNodeElement<BakedNode>() {
    override fun create() = BakedNode(key, alpha, region, draw)

    override fun update(node: BakedNode) = node.update(key, alpha, region, draw)

    override fun equals(other: Any?) = other is BakedElement && other.key == key && other.alpha == alpha && other.region == region

    override fun hashCode() = (key.hashCode() * 31 + alpha.hashCode()) * 31 + region.hashCode()
}

private class Bake(val image: ImageBitmap?, val topLeft: Offset)

private class BakedNode(
    var key: Any?,
    var alpha: Float,
    var region: ((Size) -> Rect)?,
    var drawing: DrawScope.() -> Unit,
) : Modifier.Node(), DrawModifierNode {
    private val cache = BakeCache<Bake>()

    fun update(key: Any?, alpha: Float, region: ((Size) -> Rect)?, drawing: DrawScope.() -> Unit) {
        this.key = key
        this.alpha = alpha
        this.region = region
        this.drawing = drawing
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val bake = cache.get(size, key to region) { bake() }
        bake.image?.let { drawImage(it, topLeft = bake.topLeft, alpha = alpha) }
        drawContent()
    }

    private fun DrawScope.bake(): Bake {
        val area = region?.invoke(size) ?: Rect(Offset.Zero, size)
        val width = area.width.roundToInt()
        val height = area.height.roundToInt()
        if (width <= 0 || height <= 0) return Bake(null, area.topLeft)
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(this, layoutDirection, Canvas(image), size) {
            translate(-area.left, -area.top) { drawing() }
        }
        return Bake(image, area.topLeft)
    }
}
