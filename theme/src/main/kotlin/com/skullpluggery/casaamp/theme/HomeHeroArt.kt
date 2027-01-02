/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.decode.DataSource
import coil3.toBitmap
import coil3.transform.Transformation
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt

/* All positions down are fractions of the hero's height. */
internal const val HOME_HERO_DIM = 0.36f

/* The least the shade adds from the text's top on: with the dim, white artwork is then dark enough for the secondary
   text. It comes in over TEXT_SHADE_RISE above the text. */
internal const val TEXT_SHADE = 0.54f
private const val TEXT_SHADE_RISE = 0.28f
private const val BACKDROP_ALONE_FROM = 0.98f

private val topShade = listOf(0f to 0.86f, 0.22f to 0.59f, 0.463f to 0f)

/* Where the bar's items stand on their own backing only the system's bar is shaded. */
private val topShadeBacked = listOf(0f to 0.7f, 0.12f to 0.6f, 0.34f to 0f)

/* Beside the text the shade has to end, and over plain artwork whatever ends soon reads as a shape. So it is no more than
   light that falls in from the right: it goes over all the width that the text leaves, and above the text it only weakens,
   to this part of itself at the hero's top. */
private const val TEXT_SHADE_AT_TOP = 0.25f
private const val TEXT_SHADE_BESIDE_LEAST = 0.4f
private const val SHADE_STOPS = 24
private const val BACKDROP_FROM_BACKED = 0.55f
private val softness = listOf(0f to 1f, 0.16f to 0.85f, 0.46f to 0f, 0.5f to 0f, 0.775f to 0.85f, 1f to 1f)
private val softnessBelow = softness.filter { (at) -> at >= 0.5f }

/* The soft copy has this many rows, whatever the picture's size. */
private const val SOFT_ROWS = 64
private const val SOFT_RADIUS = 2
private const val SOFT_PASSES = 2

internal const val HERO_CROP_FROM_TOP = 0.25f

private const val WIPE_STOPS = 8

/* A pager comes to rest a hair beside its page. */
private const val AT_REST = 0.001f

private fun topShadeStops(barHasBacking: Boolean, shadedTop: Boolean) = if (!shadedTop) null else if (barHasBacking) topShadeBacked else topShade

private fun softnessStops(shadedTop: Boolean) = if (shadedTop) softness else softnessBelow

internal fun topShadeAt(y: Float, barHasBacking: Boolean = false, shadedTop: Boolean = true): Float = topShadeStops(barHasBacking, shadedTop)?.let { between(it, y) } ?: 0f

internal fun textShadeAt(y: Float, textTop: Float): Float =
    TEXT_SHADE * eased(((y - textTop + TEXT_SHADE_RISE) / TEXT_SHADE_RISE).coerceIn(0f, 1f))

/* The shade of a text with artwork beside it is the product of these two; `x` and `textEnd` are parts of the width. */
internal fun besideShadeDown(y: Float, textTop: Float): Float =
    TEXT_SHADE * (TEXT_SHADE_AT_TOP + (1 - TEXT_SHADE_AT_TOP) * smooth((y / textTop).coerceIn(0f, 1f)))

internal fun besideShadeAcross(x: Float, textEnd: Float): Float =
    1 - smooth(((x - textEnd) / maxOf(1 - textEnd, TEXT_SHADE_BESIDE_LEAST)).coerceIn(0f, 1f))

internal fun backdropAt(y: Float, textTop: Float): Float =
    eased(((y - textTop) / (BACKDROP_ALONE_FROM - textTop)).coerceIn(0f, 1f))

internal fun softnessAt(y: Float, shadedTop: Boolean = true): Float = between(softnessStops(shadedTop), y)

internal fun softnessDown(area: Rect, shadedTop: Boolean) = softnessStops(shadedTop).let { stops ->
    LinearGradientShader(area.topLeft, area.bottomLeft, stops.map { Color.Black.copy(alpha = it.second) }, stops.map { it.first })
}

private fun between(stops: List<Pair<Float, Float>>, at: Float): Float {
    val next = stops.indexOfFirst { it.first > at }
    if (next == -1) return stops.last().second
    if (next == 0) return stops.first().second
    val (fromAt, from) = stops[next - 1]
    val (toAt, to) = stops[next]
    return from + (to - from) * (at - fromAt) / (toAt - fromAt)
}

/* Where the feather of the picture coming in from the right begins and ends, as fractions of the width: nothing of it
   shows before the start, all of it after the end. */
internal fun wipeEdge(progress: Float): ClosedFloatingPointRange<Float> {
    val start = 1f - progress * (1f + CasaMotion.PICTURE_FEATHER)
    return start..start + CasaMotion.PICTURE_FEATHER
}

/* Where the pager is: at rest on `page`, or `part` of the way from it to the next one. */
internal data class Turn(val page: Int, val part: Float)

internal fun turnAt(position: Float): Turn {
    val nearest = position.roundToInt()
    if (abs(position - nearest) < AT_REST) return Turn(nearest, 0f)
    return Turn(floor(position).toInt(), position - floor(position))
}

/* How a picture stands that is `offset` pages beside the middle: pushed that way, slower than the page, and enlarged just
   so far that it still fills the hero. */
internal data class Drift(val scale: Float, val shift: Float)

internal fun driftAt(offset: Float) = Drift(scale = 1f + 2 * CasaMotion.PICTURE_TRAVEL * abs(offset), shift = offset * CasaMotion.PICTURE_TRAVEL)

/* The dimmed artwork behind the top of Home and of an artist's page, from edge to edge and under the system's bar, melting into the backdrop at
   its bottom. `pages` are the pictures' addresses, null where a page has none. The one at `settled` and those beside it are
   loaded; when `target` is there, or cannot be, `onLoaded` or `onFailed` tells so. At `position`, in pages, the next picture lies over
   the one before by as much as the page is turned; a page that gets another picture where it is wipes it in. The hero is
   `height` tall, its text begins at `textTop`, and the page is scrolled by `scrolled`, all in pixels and, as the position,
   read only when drawing. `textEnd` is where the text ends, as a part of the width, in a window wide enough to leave some of
   it: its shade ends beside it, so the rest of the artwork stays bright. While something else shows the picture (`covered`) a new one is there at
   once, and while that is on its way to this place or from it (`hidden`) nothing is drawn. This element's own size is what a picture is baked
   for: turning a page draws two finished pictures and blurs nothing. Without a `shadedTop` the picture is whole at its upper end, neither
   shaded nor soft, and the status bar's icons go by what is under them while the page is `there`: this picture, or until that is loaded
   the `card`'s. */
@Composable
fun HomeHeroArt(
    pages: List<String?>,
    settled: Int,
    position: () -> Float,
    target: String?,
    onLoaded: (url: String) -> Unit,
    onFailed: (url: String) -> Unit,
    height: () -> Float,
    textTop: () -> Float,
    scrolled: () -> Float,
    modifier: Modifier = Modifier,
    barHasBacking: Boolean = false,
    textEnd: (() -> Float)? = null,
    covered: () -> Boolean = { false },
    hidden: () -> Boolean = { false },
    pictures: HeroPictures = remember { HeroPictures() },
    shadedTop: Boolean = true,
    there: () -> Boolean = { true },
    card: ImageBitmap? = null,
) {
    val context = LocalContext.current
    val motion = LocalEffects.current.motion
    val backdrop = LocalBackdrop.current
    var box by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val reportLoaded by rememberUpdatedState(onLoaded)
    val reportFailed by rememberUpdatedState(onFailed)
    LaunchedEffect(pages, settled, box) {
        if (box == IntSize.Zero) return@LaunchedEffect
        val near = listOf(settled, settled + 1, settled - 1).mapNotNull(pages::getOrNull).distinct()
        near.filter { pictures.of(it)?.box != box }.forEach { pictures.loaded(it, loadPicture(context, it, box, shadedTop)) }
        pictures.keep(near)
    }
    val url = pages.getOrNull(settled)
    val picture = pictures.of(url)
    val failed = pictures.failed(url)
    val targetLoaded = pictures.of(target) != null
    val targetFailed = pictures.failed(target)
    LaunchedEffect(target, targetLoaded, targetFailed) {
        if (target != null && targetLoaded) reportLoaded(target)
        if (target != null && targetFailed) reportFailed(target)
    }
    LaunchedEffect(pages, settled, picture, failed) { pictures.settle(pages, settled, picture, waiting = url != null && picture == null && !failed, motion && !covered()) }
    if (!shadedTop) {
        UnderStatusBar(
            pictures,
            card.takeUnless { failed },
            box,
            there,
            height,
            scrolled,
            pictureScrolled = { if (motion) scrolled() * (1 - CasaMotion.SCROLL_LAG) else scrolled() },
            aspect = { box.width / height() },
            shadeAt = { y -> darkAt(y, textTop() / height(), textEnd?.invoke(), barHasBacking) },
        )
    }
    Box(
        modifier = modifier
            .onSizeChanged { box = it }
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                /* Whole pixels, or a row of the picture would show under the edge of the backdrop over it. */
                val area = Rect(Offset(0f, -round(scrolled())), Size(size.width, ceil(height())))
                if (area.isEmpty || area.bottom <= 0f || hidden()) return@drawBehind
                val turn = turnAt(position())
                val wipe = pictures.resting.takeIf { turn.part == 0f && turn.page == pictures.restingPage }
                val from = if (wipe == null) pictures.imageAt(pages, turn.page) else null
                val to = if (turn.part == 0f) null else pictures.imageAt(pages, turn.page + 1)
                val presence = wipe?.presence ?: presenceOf(from != null, to != null, turn.part)
                if (presence == 0f) return@drawBehind
                clipRect(top = area.top, bottom = area.bottom) {
                    translate(top = if (motion) -area.top * CasaMotion.SCROLL_LAG else 0f) {
                        if (wipe != null) drawWipe(wipe.leaving, wipe.shown, wipe.progress, area) else drawTurn(from, to, turn.part, area, motion)
                    }
                    shades(area, presence, textTop() / area.height, textEnd?.invoke(), barHasBacking, shadedTop)
                }
                melt(backdrop, origin - backdrop.origin, area, textTop() / area.height, barHasBacking)
            },
    )
}

/* How much of the picture the shades for the text and the backdrop take toward the sides of the window, at `y`. Beside the text that is
   half of its shade, which ends before the other side. */
internal fun darkAt(y: Float, textTop: Float, textEnd: Float?, barHasBacking: Boolean): Float {
    val text = textIn(textTop)
    val shade = if (textEnd == null) textShadeAt(y, text) else besideShadeDown(y, text) / 2
    return 1 - (1 - shade) * (1 - backdropAt(y, backdropFrom(text, barHasBacking)))
}

private fun backdropFrom(text: Float, barHasBacking: Boolean) = if (barHasBacking) maxOf(text, BACKDROP_FROM_BACKED) else text

private fun textIn(textTop: Float) = textTop.coerceIn(TEXT_SHADE_RISE, BACKDROP_ALONE_FROM - TEXT_SHADE_RISE)

internal fun DrawScope.shades(area: Rect, strength: Float, textTop: Float, textEnd: Float?, barHasBacking: Boolean, shadedTop: Boolean) {
    val text = textIn(textTop)
    topShadeStops(barHasBacking, shadedTop)?.let { shade(it, Rect(Offset.Zero, area.size), strength) }
    if (textEnd == null) {
        shade(easedStops(solid = text, gone = text - TEXT_SHADE_RISE).reversed().map { (at, alpha) -> at to alpha * TEXT_SHADE }, area, strength)
    } else {
        shadeBeside(area, strength, text, textEnd)
    }
}

internal fun DrawScope.melt(backdrop: BackdropState, origin: Offset, area: Rect, textTop: Float, barHasBacking: Boolean, strength: Float = 1f) {
    val text = textIn(textTop)
    val cover = easedStops(solid = BACKDROP_ALONE_FROM, gone = backdropFrom(text, barHasBacking)).reversed()
    val mask = LinearGradientShader(area.topLeft, area.bottomLeft, cover.map { Color.Black.copy(alpha = it.second * strength) }, cover.map { it.first })
    paintBackdrop(backdrop, origin, area, mask)
}

internal fun presenceOf(from: Boolean, to: Boolean, part: Float): Float = when {
    from && to -> 1f
    from -> 1f - part
    to -> part
    else -> 0f
}

/* The pictures near the page in view, and the change of the one it rests on. */
@Stable
class HeroPictures {
    private val images = mutableStateMapOf<String, HomeHeroPicture>()
    private val without = mutableStateMapOf<String, Unit>()
    internal val resting = Wipe<ImageBitmap>()
    internal var restingPage by mutableIntStateOf(0)
        private set
    private var restingPages = emptyList<String?>()

    internal fun of(url: String?): HomeHeroPicture? = url?.let(images::get)
    internal fun failed(url: String?): Boolean = url != null && url in without
    internal fun imageAt(pages: List<String?>, page: Int): ImageBitmap? = of(pages.getOrNull(page))?.image

    internal fun loaded(url: String, picture: HomeHeroPicture?) {
        if (picture == null) without[url] = Unit else {
            images[url] = picture
            without -= url
        }
    }

    internal fun keep(urls: List<String>) {
        images.keys.retainAll(urls.toSet())
        without.keys.retainAll(urls.toSet())
    }

    /* A page that was turned to has its picture already. One whose picture is another now, or that took the place of the one
       in view, keeps the old one until the new one is there and wipes it in. */
    internal suspend fun settle(pages: List<String?>, page: Int, picture: HomeHeroPicture?, waiting: Boolean, motion: Boolean) {
        val turned = page != restingPage && pages == restingPages
        restingPage = page
        restingPages = pages
        if (waiting && !turned) return resting.show(resting.shown, motion)
        resting.show(picture?.image, motion = motion && !turned && !(picture?.atHand == true && resting.shown == null))
    }
}

private fun DrawScope.shade(stops: List<Pair<Float, Float>>, area: Rect, strength: Float) = drawRect(
    brush = Brush.verticalGradient(*stops.map { (at, alpha) -> at to Color.Black.copy(alpha = alpha * strength) }.toTypedArray(), startY = area.top, endY = area.bottom),
    topLeft = area.topLeft,
    size = area.size,
)

private fun DrawScope.shadeBeside(area: Rect, strength: Float, textTop: Float, textEnd: Float) {
    val at = List(SHADE_STOPS + 1) { it / SHADE_STOPS.toFloat() }
    val down = LinearGradientShader(area.topLeft, area.bottomLeft, at.map { Color.Black.copy(alpha = besideShadeDown(it, textTop)) }, at)
    val across = LinearGradientShader(area.topLeft, area.topRight, at.map { Color.Black.copy(alpha = besideShadeAcross(it, textEnd)) }, at)
    drawRect(ShaderBrush(ComposeShader(down, across, PorterDuff.Mode.DST_IN)), topLeft = area.topLeft, size = area.size, alpha = strength)
}

/* Without `motion` the pictures stand still and only fade. */
private fun DrawScope.drawTurn(from: ImageBitmap?, to: ImageBitmap?, part: Float, area: Rect, motion: Boolean) {
    if (motion && from != null && to != null) return drawWipe(from, to, part, area)
    from?.let { picture(it, area, alpha = if (to == null) 1f - part else 1f) }
    to?.let { picture(it, area, alpha = part) }
}

internal fun DrawScope.drawWipe(leaving: ImageBitmap?, coming: ImageBitmap?, progress: Float, area: Rect) {
    if (coming == null || leaving == null) {
        coming?.let { picture(it, area, alpha = progress) }
        leaving?.let { picture(it, area, alpha = 1f - progress) }
        return
    }
    drifting(-progress, area) { picture(leaving, area) }
    val edge = wipeEdge(progress)
    val from = (edge.start * size.width).coerceAtLeast(0f)
    val solidFrom = edge.endInclusive * size.width
    clipRect(left = from, top = area.top, bottom = area.bottom) {
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(from, area.top, area.right, area.bottom), Paint())
        drifting(1f - progress, area) { picture(coming, area) }
        val stops = Array(WIPE_STOPS + 1) { i -> (i / WIPE_STOPS.toFloat()).let { it to Color.Black.copy(alpha = smooth(it)) } }
        drawRect(
            brush = Brush.horizontalGradient(*stops, startX = edge.start * size.width, endX = solidFrom),
            topLeft = area.topLeft,
            size = area.size,
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

private fun DrawScope.drifting(offset: Float, area: Rect, draw: DrawScope.() -> Unit) {
    val drift = driftAt(offset)
    withTransform({
        translate(left = drift.shift * area.width)
        scale(drift.scale, drift.scale, pivot = area.center)
    }, draw)
}

private fun smooth(t: Float) = t * t * (3 - 2 * t)

/* Cropped again only where the hero is not the size the picture was baked for. */
private fun DrawScope.picture(image: ImageBitmap, area: Rect, alpha: Float = 1f) {
    val (width, height) = coverCrop(image.width, image.height, area.width / area.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - width) / 2, (image.height - height) / 2),
        srcSize = IntSize(width, height),
        dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
        dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
        alpha = alpha,
    )
}

/* One picture giving way to the next. Where there is no other, a picture fades in, or out. A change during a change lets
   the one under way end quickly first, and passes over those that came and went meanwhile. */
@Stable
internal class Wipe<T : Any> {
    var leaving by mutableStateOf<T?>(null)
        private set
    var shown by mutableStateOf<T?>(null)
        private set
    private val animation = Animatable(1f)
    val progress: Float get() = animation.value

    val presence: Float
        get() = when {
            shown == null && leaving == null -> 0f
            shown == null -> 1f - progress
            leaving == null -> progress
            else -> 1f
        }

    suspend fun show(next: T?, motion: Boolean) {
        if (progress < 1f) {
            if (motion) animation.animateTo(1f, CasaMotion.pictureHurries) else animation.snapTo(1f)
        }
        if (next === shown) return settle()
        if (!motion) {
            shown = next
            return settle()
        }
        leaving = shown
        animation.snapTo(0f)
        shown = next
        animation.animateTo(1f, if (next != null && leaving != null) CasaMotion.pictureChange() else CasaMotion.pictureOnlyFades)
        settle()
    }

    private fun settle() {
        leaving = null
    }
}

internal class HomeHeroPicture(val image: ImageBitmap, val box: IntSize, val atHand: Boolean)

/* Reads the picture at `url` ahead as `HomeHeroArt` draws it in a `box` of this size, and tells whether it could be read. */
suspend fun preloadHeroPicture(context: Context, url: String, box: IntSize, shadedTop: Boolean): Boolean = loadPicture(context, url, box, shadedTop) != null

private suspend fun loadPicture(context: Context, url: String, box: IntSize, shadedTop: Boolean): HomeHeroPicture? =
    load(context, url, box, HomeHeroBake(box.width, box.height, shadedTop))?.let {
        HomeHeroPicture(it.image.toBitmap().asImageBitmap(), box, atHand = it.dataSource == DataSource.MEMORY_CACHE)
    }

/* The picture cropped to the hero's shape, soft at the bottom and a `shadedTop`, and dimmed. */
internal data class HomeHeroBake(val boxWidth: Int, val boxHeight: Int, val shadedTop: Boolean) : Transformation() {
    override val cacheKey = "HomeHeroBake($boxWidth,$boxHeight,$shadedTop)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val (width, height) = coverCrop(input.width, input.height, boxWidth.toFloat() / boxHeight)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, ((input.height - height) * HERO_CROP_FROM_TOP).roundToInt(), width, height)
        val baked = bakeHomeHero(Pixels(argb, width, height), shadedTop)
        return Bitmap.createBitmap(baked.argb, width, height, Bitmap.Config.ARGB_8888)
    }
}

/* Every pixel of the picture goes through here, so nothing is made for one: that alone took seconds on a slow device. */
internal fun bakeHomeHero(image: Pixels, shadedTop: Boolean = true): Pixels {
    val soft = SoftCopy(image)
    val out = IntArray(image.argb.size)
    val softRow = FloatArray(image.width * 3)
    for (y in 0 until image.height) {
        val softness = softnessAt((y + 0.5f) / image.height, shadedTop)
        if (softness > 0f) soft.readRow(y, softRow)
        for (x in 0 until image.width) {
            val i = y * image.width + x
            val argb = image.argb[i]
            val cover = (argb ushr 24) / 255f
            var red = (argb shr 16 and 0xFF) * cover
            var green = (argb shr 8 and 0xFF) * cover
            var blue = (argb and 0xFF) * cover
            if (softness > 0f) {
                red += (softRow[x * 3] - red) * softness
                green += (softRow[x * 3 + 1] - green) * softness
                blue += (softRow[x * 3 + 2] - blue) * softness
            }
            out[i] = (0xFF shl 24) or (dimmed(red) shl 16) or (dimmed(green) shl 8) or dimmed(blue)
        }
    }
    return Pixels(out, image.width, image.height)
}

private fun dimmed(channel: Float): Int = (channel * (1 - HOME_HERO_DIM) + 0.5f).toInt()

/* The whole of a picture as soft as `bakeHomeHero` makes the crop of it that a hero of this `aspect` shows. */
internal fun softWhole(image: Pixels, aspect: Float): Pixels {
    val (_, cropped) = coverCrop(image.width, image.height, aspect)
    return SoftCopy(image, rows = (SOFT_ROWS * image.height / cropped.toFloat()).roundToInt()).toPixels()
}

/* The image averaged down to a few cells and blurred there; `readRow` reads a row of the image back from them,
   smoothly, as red, green and blue in turn. */
private class SoftCopy(private val image: Pixels, rows: Int = SOFT_ROWS) {
    private val cell = max(1f, image.height / rows.toFloat())
    private val width = max(1, (image.width / cell).toInt())
    private val height = max(1, (image.height / cell).toInt())
    private val cells = (0 until SOFT_PASSES).fold(averaged()) { from, _ -> blurred(blurred(from, across = 1, down = 0), across = 0, down = 1) }

    private fun averaged(): FloatArray {
        val sums = FloatArray(width * height * 3)
        val counts = IntArray(width * height)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val at = y * height / image.height * width + x * width / image.width
            val argb = image.argb[y * image.width + x]
            val cover = (argb ushr 24) / 255f
            sums[at * 3] += (argb shr 16 and 0xFF) * cover
            sums[at * 3 + 1] += (argb shr 8 and 0xFF) * cover
            sums[at * 3 + 2] += (argb and 0xFF) * cover
            counts[at]++
        }
        return FloatArray(sums.size) { sums[it] / counts[it / 3] }
    }

    private fun blurred(from: FloatArray, across: Int, down: Int) = FloatArray(from.size) { i ->
        val column = i / 3 % width
        val row = i / 3 / width
        var sum = 0f
        for (d in -SOFT_RADIUS..SOFT_RADIUS) {
            sum += from[((row + d * down).coerceIn(0, height - 1) * width + (column + d * across).coerceIn(0, width - 1)) * 3 + i % 3]
        }
        sum / (2 * SOFT_RADIUS + 1)
    }

    fun toPixels() = Pixels(IntArray(width * height) { i -> (0xFF shl 24) or (shade(i * 3) shl 16) or (shade(i * 3 + 1) shl 8) or shade(i * 3 + 2) }, width, height)

    private fun shade(at: Int) = (cells[at] + 0.5f).toInt().coerceIn(0, 255)

    fun readRow(y: Int, into: FloatArray) {
        val row = ((y + 0.5f) * height / image.height - 0.5f).coerceIn(0f, height - 1f)
        val above = row.toInt() * width
        val below = min(row.toInt() + 1, height - 1) * width
        val dy = row - row.toInt()
        for (x in 0 until image.width) {
            val column = ((x + 0.5f) * width / image.width - 0.5f).coerceIn(0f, width - 1f)
            val left = column.toInt()
            val right = min(left + 1, width - 1)
            val dx = column - left
            for (c in 0..2) {
                val top = cells[(above + left) * 3 + c] * (1 - dx) + cells[(above + right) * 3 + c] * dx
                val bottom = cells[(below + left) * 3 + c] * (1 - dx) + cells[(below + right) * 3 + c] * dx
                into[x * 3 + c] = top + (bottom - top) * dy
            }
        }
    }
}
