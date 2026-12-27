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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/* Keeps one baked value per size and key. A new size, like the first one, is baked at once: there is nothing right to
   show in the meantime. For a new key the value kept is returned while the new one is baked on `worker`, and `changed`
   says when it is ready; `bake` then runs off the thread that draws. */
internal class BakeCache<T : Any>(
    private val scope: () -> CoroutineScope,
    private val changed: () -> Unit,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private class Kept<T>(val size: Size, val key: Any?, val value: T)

    private var kept: Kept<T>? = null
    private var nextKey: Any? = null
    private var next: Job? = null

    fun get(size: Size, key: Any?, bake: () -> T): T {
        val shown = kept
        if (shown == null || shown.size != size) {
            next?.cancel()
            return bake().also { kept = Kept(size, key, it) }
        }
        if (shown.key == key) {
            next?.cancel()
        } else if (nextKey != key || next?.isActive != true) {
            next?.cancel()
            nextKey = key
            next = scope().launch {
                kept = Kept(size, key, withContext(worker) { bake() })
                changed()
            }
        }
        return shown.value
    }
}

/*
 * Draws once into an image of `region` (the whole size unless given) and then draws only that image. It is baked
 * again only when the size or `key` changes, never because the drawing lambda is a new instance after a
 * recomposition, so `key` must hold everything the drawing depends on. The drawing sees the whole size. For a new `key`
 * it runs on a worker thread while the previous image stays, so it must not read state.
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

private fun bake(size: Size, area: Rect, density: Density, direction: LayoutDirection, draw: DrawScope.() -> Unit): Bake {
    val width = area.width.roundToInt()
    val height = area.height.roundToInt()
    if (width <= 0 || height <= 0) return Bake(null, area.topLeft)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(density, direction, Canvas(image), size) {
        translate(-area.left, -area.top) { draw() }
    }
    return Bake(image, area.topLeft)
}

private class BakedNode(
    var key: Any?,
    var alpha: Float,
    var region: ((Size) -> Rect)?,
    var drawing: DrawScope.() -> Unit,
) : Modifier.Node(), DrawModifierNode {
    private val cache = BakeCache<Bake>(scope = { coroutineScope }, changed = { invalidateDraw() })

    fun update(key: Any?, alpha: Float, region: ((Size) -> Rect)?, drawing: DrawScope.() -> Unit) {
        this.key = key
        this.alpha = alpha
        this.region = region
        this.drawing = drawing
    }

    override fun ContentDrawScope.draw() {
        val bake = cache.get(size, key to region, bakery())
        bake.image?.let { drawImage(it, topLeft = bake.topLeft, alpha = alpha) }
        drawContent()
    }

    /* Takes what it needs from the draw scope now: the scope is only valid during this draw. */
    private fun DrawScope.bakery(): () -> Bake {
        val whole = size
        val area = region?.invoke(whole) ?: Rect(Offset.Zero, whole)
        val screen = Density(density, fontScale)
        val direction = layoutDirection
        val draw = drawing
        return { bake(whole, area, screen, direction, draw) }
    }
}
