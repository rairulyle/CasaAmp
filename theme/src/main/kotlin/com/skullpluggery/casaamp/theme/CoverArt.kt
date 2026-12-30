package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toRect
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.pxOrElse
import coil3.toBitmap
import coil3.transform.Transformation
import kotlin.math.min
import kotlin.math.roundToInt

/* How much of the height a tall image loses is cut from its top: a face sits in the upper middle. */
private const val CROP_FROM_TOP = 0.15f

private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 16

/* Where the cover starts to melt, as a fraction of its own length toward the text. */
internal const val MELT_FROM = 0.6f

/* A cover brighter than this on average is dimmed to it: a plain white one would light up the room. */
private const val BRIGHTEST_MEAN = 0.82f

/* How a cover melts into the background: only toward the text, which stands below or beside it. */
internal enum class FadeShape { BELOW, BESIDE }

/* Baked for the size of `bounds`, and cropped again only while that is changing. */
private fun DrawScope.drawCropped(image: ImageBitmap, bounds: IntRect, alpha: Float) {
    val (width, height) = coverCrop(image.width, image.height, bounds.width.toFloat() / bounds.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - width) / 2, (image.height - height) / 2),
        srcSize = IntSize(width, height),
        dstOffset = bounds.topLeft,
        dstSize = bounds.size,
        alpha = alpha,
    )
}

/* Decoded no larger than it takes to fill `box`. */
internal suspend fun load(context: Context, url: String, box: IntSize, baking: Transformation?): SuccessResult? = orNoArtwork {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(box.width, box.height)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .apply { baking?.let { transformations(it) } }
        .build()
    SingletonImageLoader.get(context).execute(request) as? SuccessResult
}

internal class Pixels(val argb: IntArray, val width: Int, val height: Int)

/* The record's label: it keeps showing the previous track's image until the new one has loaded, then fades between them
   for as long as the backdrop does; an image that was still at hand when there was none shows at once. The same track's
   image for another size takes the place of the one shown, wherever its fade is. Without artwork, or while that cannot be
   loaded, `plain` is drawn, which takes part in the fades. Not AsyncImage's own crossfade: its last frame still shows the
   old image. */
@Composable
internal fun HeldArtwork(url: String?, modifier: Modifier = Modifier, alpha: Float = 1f, plain: DrawScope.() -> Unit) {
    val context = LocalContext.current
    if (url != null && LocalInspectionMode.current) return AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, alpha = alpha, modifier = modifier)
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    val images = remember { Crossfade<HeldImage>() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val retry = rememberImageRetry(url)
    LaunchedEffect(url, box, retry.askedOn) {
        if (box == IntSize.Zero) return@LaunchedEffect
        val result = url?.let { load(context, it, box, baking = null) }
        retry.failed = url != null && result == null
        val image = result?.image?.toBitmap()?.asImageBitmap()
        val held = images.above?.takeIf { it.url == url }
        when {
            held == null || held.image == null && image != null ->
                images.begin(HeldImage(url, image), crossfade = motion, fromNothing = image != null && result.dataSource != DataSource.MEMORY_CACHE)
            image != null -> held.image = image
        }
    }
    RunCrossfade(images)
    Box(
        modifier = modifier.onSizeChanged { box = it }.drawBehind {
            plain()
            images.forEachShown { held, strength ->
                val image = held.image
                if (image == null) asOne(strength, plain) else drawCropped(image, IntRect(IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt())), alpha * strength)
            }
        },
    )
}

@Stable
private class HeldImage(val url: String?, image: ImageBitmap?) {
    var image by mutableStateOf(image)
}

/* The cover's fade, baked into the image: cropped to the shape it is shown in, as ContentScale.Crop would,
   then faded, so the image lines up with the fade wherever it is drawn. */
internal data class CoverFade(val shape: FadeShape) : Transformation() {
    override val cacheKey = "CoverFade($shape)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val aspect = size.width.pxOrElse { input.width }.toFloat() / size.height.pxOrElse { input.height }
        val (width, height) = coverCrop(input.width, input.height, aspect)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, ((input.height - height) * cropFromTop(shape)).roundToInt(), width, height)
        val faded = fadeCover(calmed(Pixels(argb, width, height)), shape)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

internal fun coverCrop(width: Int, height: Int, boxAspect: Float): Pair<Int, Int> =
    min(width, (height * boxAspect).roundToInt()).coerceAtLeast(1) to min(height, (width / boxAspect).roundToInt()).coerceAtLeast(1)

/* The share cut from the top of an image taller than its box: a cover that melts away at the bottom keeps its head. */
internal fun cropFromTop(shape: FadeShape): Float = if (shape == FadeShape.BELOW) CROP_FROM_TOP else 0.5f

/* The cover's own alpha times the fade at each pixel's centre. */
internal fun fadeCover(image: Pixels, shape: FadeShape): Pixels {
    val across = acrossStops(shape).let { stops -> FloatArray(image.width) { alphaAt(stops, (it + 0.5f) / image.width) } }
    val down = downStops(shape).let { stops -> FloatArray(image.height) { alphaAt(stops, (it + 0.5f) / image.height) } }
    return Pixels(
        IntArray(image.argb.size) { i ->
            val argb = image.argb[i]
            val alpha = dithered((argb ushr 24) * across[i % image.width] * down[i / image.width], i % image.width, i / image.width)
            (alpha shl 24) or (argb and 0xFFFFFF)
        },
        image.width,
        image.height,
    )
}

/* Rounded up or down by where the pixel is (interleaved gradient noise). A fade from left to right rounds alike down
   a whole column, which shows as stripes on a large screen. A whole number stays as it is: a noise just under 1 would
   round 255 up to 256, an alpha of nothing. */
internal fun dithered(value: Float, x: Int, y: Int): Int {
    val whole = value.toInt()
    if (value == whole.toFloat()) return whole
    val noise = 52.9829189f * fraction(0.06711056f * x + 0.00583715f * y)
    return min((value + fraction(noise)).toInt(), whole + 1)
}

/* Of a positive value. Rounding down is far slower on every pixel of a cover. */
private fun fraction(value: Float) = value - value.toInt()

internal fun calmed(image: Pixels): Pixels {
    val mean = image.argb.sumOf { ((it shr 16 and 0xFF) + (it shr 8 and 0xFF) + (it and 0xFF)).toLong() } / (3f * 255 * image.argb.size)
    if (mean <= BRIGHTEST_MEAN) return image
    val scale = BRIGHTEST_MEAN / mean
    val dim = IntArray(256) { (it * scale).roundToInt() }
    return Pixels(
        IntArray(image.argb.size) { i ->
            val argb = image.argb[i]
            (argb and (0xFF shl 24)) or (dim[argb shr 16 and 0xFF] shl 16) or (dim[argb shr 8 and 0xFF] shl 8) or dim[argb and 0xFF]
        },
        image.width,
        image.height,
    )
}

/* How much of the cover shows at `x`, `y` (fractions of its box), as the gradients interpolate their stops. */
internal fun coverFadeAlpha(x: Float, y: Float, shape: FadeShape): Float = alphaAt(acrossStops(shape), x) * alphaAt(downStops(shape), y)

/* From 0 to 1 without a corner at either end: where a fade's slope changes at once, the eye sees a line. */
internal fun eased(t: Float): Float = t * t * t * (t * (t * 6 - 15) + 10)

/* Stops as (position, alpha), from 1 at `solid` to 0 at `gone`. */
internal fun easedStops(solid: Float, gone: Float): List<Pair<Float, Float>> = List(FADE_STOPS + 1) { i ->
    val t = i.toFloat() / FADE_STOPS
    solid + (gone - solid) * t to 1 - eased(t)
}

private fun acrossStops(shape: FadeShape) = when (shape) {
    FadeShape.BELOW -> unfaded
    FadeShape.BESIDE -> meltStops
}

private fun downStops(shape: FadeShape) = when (shape) {
    FadeShape.BELOW -> meltStops
    FadeShape.BESIDE -> unfaded
}

private val meltStops = easedStops(MELT_FROM, 1f)
private val unfaded = listOf(0f to 1f, 1f to 1f)

private fun alphaAt(stops: List<Pair<Float, Float>>, at: Float): Float {
    val next = stops.indexOfFirst { it.first > at }
    return when (next) {
        -1 -> stops.last().second
        0 -> stops.first().second
        else -> {
            val (fromAt, from) = stops[next - 1]
            val (toAt, to) = stops[next]
            from + (to - from) * (at - fromAt) / (toAt - fromAt)
        }
    }
}

private fun fadeShader(stops: List<Pair<Float, Float>>, color: Color, from: Offset, to: Offset) =
    LinearGradientShader(from, to, stops.map { color.copy(alpha = color.alpha * it.second) }, stops.map { it.first })

/* With no artwork: the fill, drawn through the same fade as a cover, and a note in its middle. */
internal fun DrawScope.drawPlaceholder(shape: FadeShape, bounds: IntRect, colors: CasaColors) {
    val area = bounds.toRect()
    val down = fadeShader(downStops(shape), Color.Black, area.topLeft, area.bottomLeft)
    val across = fadeShader(acrossStops(shape), colors.fill, area.topLeft, area.topRight)
    drawRect(ShaderBrush(ComposeShader(across, down, PorterDuff.Mode.DST_IN)), topLeft = area.topLeft, size = area.size)
    val side = area.minDimension * PLACEHOLDER_ICON_FRACTION
    val corner = area.center - Offset(side / 2, side / 2)
    translate(corner.x, corner.y) {
        scale(side / noteViewport, pivot = Offset.Zero) { drawPath(notePath, colors.textTertiary) }
    }
}

private val noteViewport by lazy { Icons.Rounded.MusicNote.viewportWidth }

private val notePath by lazy {
    Path().apply { Icons.Rounded.MusicNote.root.filterIsInstance<VectorPath>().forEach { addPath(it.pathData.toPath()) } }
}
