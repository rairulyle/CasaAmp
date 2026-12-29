package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.tooling.preview.Preview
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
import com.skullpluggery.casaamp.core.theme.Themes
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

private const val SOLID_TO_RIGHT = 0.5f
private const val GONE_TO_RIGHT = 0.98f
private const val SOLID_FROM_LEFT_CENTRED = 0.3f
private const val SOLID_TO_RIGHT_CENTRED = 0.7f
private const val GONE_TO_LEFT = 0.02f
private const val SOLID_TO_BOTTOM = 0.52f
private const val GONE_TO_BOTTOM = 0.92f
internal const val HERO_SOLID_FROM_LEFT = 0.6f
private const val HERO_GONE_TO_LEFT = 0f
/* As fractions of the screen's height: solid down to here, gone by HERO_CONTENT_TOP. */
private const val HERO_SOLID_TO = 0.2f

/* How much of the height a tall image loses is cut from its top: a face sits in the upper middle. */
private const val HERO_CROP_FROM_TOP = 0.15f

/* An image is never drawn larger than this many times its pixels: a small artist photo would turn soft. */
internal const val HERO_MAX_SCALE = 1.2f
private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 16

/* On a touch screen, where the cover starts to melt, as a fraction of its own length toward the text. */
internal const val MELT_FROM = 0.6f

/* A cover brighter than this on average is dimmed to it: a plain white one would light up the room. */
private const val BRIGHTEST_MEAN = 0.82f

/* The hero's box on a browse screen, as fractions of the screen: at its top right. The artwork fills the
   box's width and is cropped to its height. */
const val HERO_WIDTH = 0.6f
const val HERO_HEIGHT = 0.62f

/* Where Home's first shelf and Library's tabs begin, as a fraction of the screen's height. The hero has faded
   out by there, whatever the image's shape, so no artwork shows behind a title, a tab or between cards. */
const val HERO_CONTENT_TOP = 0.5f

/* How a cover melts into the background: beside the lyrics it fades toward the right, centred toward both
   sides; each also fades toward the bottom. On a touch screen it fades only toward the text, which stands below or
   beside it. */
internal enum class FadeShape { SIDE, CENTRED, BELOW, BESIDE }

/* A track without artwork has nothing to load. Its placeholder waits as long as a cover would, for the answer whether there
   are lyrics, which may move the text to the other place. */
private const val PLACEHOLDER_WAIT_MILLIS = 400L

/* Beside the lyrics the cover takes this much of the screen's width; centred it is a square as high as the screen. */
private const val COVER_WIDTH = 0.52f

/* The artwork with no edges over the whole screen: it fades out toward the right (both sides when `centred`) and the
   bottom into the background. The fade is baked into the image once per track, off the main thread, so a frame draws
   the cover as one image, with no layer. Every change goes from the picture shown to the one wanted: to another track's,
   to the other place, and to and from the placeholder of a track without artwork. The shade under the text, which starts
   at `textTop` of the height, belongs to the pictures and fades with them. */
@Composable
internal fun CoverArt(artUrl: String?, modifier: Modifier = Modifier, centred: Boolean = false, textTop: () -> Float = { TEXT_TOP }) {
    val context = LocalContext.current
    val shape = if (centred) FadeShape.CENTRED else FadeShape.SIDE
    val covers = remember { Crossfade<CoverPicture>(fadeOut = true) }
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val retry = rememberImageRetry(artUrl)
    val light by rememberUpdatedState(brightestUnderText(LocalArtwork.current, centred))
    LaunchedEffect(artUrl, shape, screen, retry.askedOn) {
        if (screen == IntSize.Zero) return@LaunchedEffect
        val result = artUrl?.let { load(context, it, coverBounds(shape, screen).size, CoverFade(shape)) }
        retry.failed = artUrl != null && result == null
        val image = result?.image?.toBitmap()?.asImageBitmap()
        val held = covers.above?.takeIf { it.url == artUrl && it.shape == shape }
        if (image == null && held == null && covers.above != null) delay(PLACEHOLDER_WAIT_MILLIS)
        when {
            held == null || held.image == null && image != null ->
                covers.begin(CoverPicture(artUrl, shape, image, light), crossfade = motion, fromNothing = image != null && result.dataSource != DataSource.MEMORY_CACHE)
            image != null -> held.image = image
        }
    }
    RunCrossfade(covers)
    val current = covers.above?.takeIf { it.url == artUrl && it.shape == shape }
    LaunchedEffect(current, light) { current?.lightTo(light, motion) }
    val colors = CasaTheme.colors
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxSize().onSizeChanged { screen = it }.drawBehind {
                covers.forEachShown { cover, strength ->
                    val bounds = coverBounds(cover.shape, IntSize(size.width.roundToInt(), size.height.roundToInt()))
                    val image = cover.image
                    if (image == null) drawPlaceholder(cover.shape, bounds, colors, strength, noteAt = size.height * textTop() / 2) else drawCropped(image, bounds, strength)
                }
            },
        )
        if (LocalInspectionMode.current && artUrl != null) {
            AsyncImage(
                model = artUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = if (centred) Modifier.align(Alignment.TopCenter).fillMaxHeight().aspectRatio(1f) else Modifier.fillMaxHeight().fillMaxWidth(COVER_WIDTH),
            )
        }
        TextShade(centred = centred, textTop = textTop, brightness = covers::brightness)
    }
}

/* A cover at the place and with the fade it was baked for, or with no `image` the placeholder. `luminance` is that of its
   brightest part under the text: one that fades out keeps its own. */
@Stable
internal class CoverPicture(val url: String?, val shape: FadeShape, image: ImageBitmap?, luminance: Float) {
    var image by mutableStateOf(image)
    private val light = Animatable(luminance)
    val luminance: Float get() = light.value

    suspend fun lightTo(luminance: Float, motion: Boolean) {
        if (motion) light.animateTo(luminance, tween(CROSSFADE_MILLIS)) else light.snapTo(luminance)
    }
}

internal fun coverBounds(shape: FadeShape, screen: IntSize): IntRect = when (shape) {
    FadeShape.CENTRED -> IntRect(IntOffset((screen.width - screen.height) / 2, 0), IntSize(screen.height, screen.height))
    else -> IntRect(IntOffset.Zero, IntSize((screen.width * COVER_WIDTH).roundToInt(), screen.height))
}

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

/* The focused item's artwork behind a browse screen, fading to nothing toward the left and the bottom, baked
   into the image as the cover's fade is: one draw at rest, no layer. Each image stands at the box's top right
   (see heroScale). `targetUrl` is loaded ahead and reported through `onLoaded` or `onFailed`; only
   `shownUrl` is drawn, and its crossfade begins in the very frame it becomes shown, so the image changes
   with whatever else changes with it. The first image fades in, and fades out when there is none to show; with reduce effects every change is at once.
   The bar's items carry their own backing, so the hero is not shaded under them. */
@Composable
fun HeroArt(targetUrl: String?, shownUrl: String?, onLoaded: (url: String) -> Unit, onFailed: (url: String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val motion = LocalEffects.current.motion
    val images = remember { Crossfade<HeroImage>(fadeOut = true) }
    val loaded = remember { mutableStateMapOf<String, ImageBitmap>() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val reportLoaded by rememberUpdatedState(onLoaded)
    val reportFailed by rememberUpdatedState(onFailed)
    LaunchedEffect(targetUrl, box) {
        if (targetUrl == null || box == IntSize.Zero) return@LaunchedEffect
        if (targetUrl !in loaded) loaded[targetUrl] = loadHero(context, targetUrl, HeroFade(box.width, box.height)) ?: return@LaunchedEffect reportFailed(targetUrl)
        reportLoaded(targetUrl)
    }
    HeroLoaded(images, loaded, targetUrl, shownUrl, motion)
    RunCrossfade(images)
    Box(
        modifier = modifier
            .onSizeChanged { box = it }
            .drawBehind {
                images.forEachShown { hero, alpha ->
                    val image = hero.image ?: return@forEachShown
                    val placed = heroPlacement(image.width.toFloat(), image.height.toFloat(), size.width)
                    drawImage(
                        image,
                        dstOffset = IntOffset(placed.left.roundToInt(), 0),
                        dstSize = IntSize(placed.width.roundToInt(), placed.height.roundToInt()),
                        alpha = alpha,
                    )
                }
            },
    )
}

/* Without an `image` nothing: what an item without artwork shows. */
internal class HeroImage(val url: String?, val image: ImageBitmap?)

/* Begins the shown item's picture in the frame that has both its url and the loaded image, whichever of them came last.
   Any other picture is on its way out from the moment its item is not the shown one, and never comes back up. */
@Composable
internal fun HeroLoaded(images: Crossfade<HeroImage>, loaded: SnapshotStateMap<String, ImageBitmap>, targetUrl: String?, shownUrl: String?, motion: Boolean) {
    val image = shownUrl?.let(loaded::get)
    SideEffect {
        val url = shownUrl.takeIf { image != null }
        if (images.above?.url != url) images.begin(HeroImage(url, image), crossfade = motion, fromNothing = true)
        loaded.keys.retainAll(setOfNotNull(targetUrl, shownUrl, images.below?.url))
    }
}

private suspend fun loadHero(context: Context, url: String, fade: HeroFade): ImageBitmap? =
    load(context, url, IntSize(fade.boxWidth, fade.boxHeight), fade)?.image?.toBitmap()?.asImageBitmap()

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

/* The hero's crop and fade, baked for a box of this size on screen. */
internal data class HeroFade(val boxWidth: Int, val boxHeight: Int) : Transformation() {
    override val cacheKey = "HeroFade($boxWidth,$boxHeight)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val rows = heroRows(input.width, input.height, boxWidth.toFloat(), boxHeight.toFloat())
        val width = input.width
        val height = rows.count()
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, 0, rows.first, width, height)
        val placed = heroPlacement(width.toFloat(), height.toFloat(), boxWidth.toFloat())
        val faded = fadeHero(calmed(Pixels(argb, width, height)), placed, boxHeight.toFloat())
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

/* The rows of an image that show in the hero's box. */
internal fun heroRows(imageWidth: Int, imageHeight: Int, boxWidth: Float, boxHeight: Float): IntRange {
    val height = min(imageHeight, ceil(boxHeight / heroScale(imageWidth.toFloat(), boxWidth)).toInt())
    val top = ((imageHeight - height) * HERO_CROP_FROM_TOP).roundToInt()
    return top until top + height
}

/* Where a cropped image stands in the hero's box, in the box's pixels: at its top right, at heroScale. The
   draw and the bake both place it so. */
internal class HeroPlacement(val left: Float, val width: Float, val height: Float)

internal fun heroPlacement(imageWidth: Float, imageHeight: Float, boxWidth: Float): HeroPlacement {
    val scale = heroScale(imageWidth, boxWidth)
    return HeroPlacement(left = boxWidth - imageWidth * scale, width = imageWidth * scale, height = imageHeight * scale)
}

/* How much of the hero shows at `x` across its box, and at `y` down a box `boxHeight` tall: nothing outside the
   image. The box starts at the screen's top, so down it the fade is set on the screen; an image that ends
   above HERO_CONTENT_TOP fades by its own bottom instead, or it would end in a hard edge. */
internal fun heroAlphaAcross(x: Float, placed: HeroPlacement): Float =
    if (x < placed.left || x > placed.left + placed.width) 0f else alphaAt(heroAcrossStops, (x - placed.left) / placed.width)

internal fun heroAlphaDown(y: Float, placed: HeroPlacement, boxHeight: Float): Float {
    val bottom = min(placed.height, boxHeight * HERO_CONTENT_TOP / HERO_HEIGHT)
    return if (y < 0f || y > bottom) 0f else alphaAt(heroDownStops, y / bottom * HERO_CONTENT_TOP)
}

/* The image's own alpha times the hero's fade at each pixel's centre, where the image is placed. */
internal fun fadeHero(image: Pixels, placed: HeroPlacement, boxHeight: Float): Pixels {
    val scale = placed.width / image.width
    val across = FloatArray(image.width) { heroAlphaAcross(placed.left + (it + 0.5f) * scale, placed) }
    val down = FloatArray(image.height) { heroAlphaDown((it + 0.5f) * scale, placed, boxHeight) }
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

/* The box's width, but never past HERO_MAX_SCALE. */
internal fun heroScale(imageWidth: Float, boxWidth: Float): Float = min(boxWidth / imageWidth, HERO_MAX_SCALE)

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
internal fun cropFromTop(shape: FadeShape): Float = if (shape == FadeShape.BELOW) HERO_CROP_FROM_TOP else 0.5f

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
    FadeShape.SIDE -> easedStops(SOLID_TO_RIGHT, GONE_TO_RIGHT)
    FadeShape.CENTRED -> easedStops(SOLID_FROM_LEFT_CENTRED, GONE_TO_LEFT).reversed() + easedStops(SOLID_TO_RIGHT_CENTRED, GONE_TO_RIGHT)
    FadeShape.BELOW -> unfaded
    FadeShape.BESIDE -> meltStops
}

private fun downStops(shape: FadeShape) = when (shape) {
    FadeShape.SIDE, FadeShape.CENTRED -> bottomStops
    FadeShape.BELOW -> meltStops
    FadeShape.BESIDE -> unfaded
}

private val bottomStops = easedStops(SOLID_TO_BOTTOM, GONE_TO_BOTTOM)
private val meltStops = easedStops(MELT_FROM, 1f)
private val unfaded = listOf(0f to 1f, 1f to 1f)

private val heroAcrossStops = easedStops(HERO_SOLID_FROM_LEFT, HERO_GONE_TO_LEFT).reversed()
private val heroDownStops = easedStops(HERO_SOLID_TO, HERO_CONTENT_TOP)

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

/* With no artwork: the fill, drawn through the same fade as a cover, and a note around `noteAt`, except in the middle,
   where the text is. */
internal fun DrawScope.drawPlaceholder(shape: FadeShape, bounds: IntRect, colors: CasaColors, alpha: Float = 1f, noteAt: Float = bounds.center.y.toFloat()) {
    val area = bounds.toRect()
    val down = fadeShader(downStops(shape), Color.Black, area.topLeft, area.bottomLeft)
    val across = fadeShader(acrossStops(shape), colors.fill, area.topLeft, area.topRight)
    drawRect(ShaderBrush(ComposeShader(across, down, PorterDuff.Mode.DST_IN)), topLeft = area.topLeft, size = area.size, alpha = alpha)
    if (shape == FadeShape.CENTRED) return
    val side = area.minDimension * PLACEHOLDER_ICON_FRACTION
    val corner = Offset(area.center.x, noteAt) - Offset(side / 2, side / 2)
    translate(corner.x, corner.y) {
        scale(side / noteViewport, pivot = Offset.Zero) { drawPath(notePath, colors.textTertiary, alpha = alpha) }
    }
}

private val noteViewport by lazy { Icons.Rounded.MusicNote.viewportWidth }

private val notePath by lazy {
    Path().apply { Icons.Rounded.MusicNote.root.filterIsInstance<VectorPath>().forEach { addPath(it.pathData.toPath()) } }
}

@Composable
private fun CoverArtPreview(artUrl: String?) = CasaThemePreview(Themes.dynamic) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop()
        CoverArt(artUrl = artUrl)
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun CoverArtWithArtPreview() = CoverArtPreview("preview")

@Preview(device = "id:tv_1080p")
@Composable
private fun CoverArtNoArtPreview() = CoverArtPreview(null)

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroArtPreview() = CasaThemePreview(Themes.dynamic) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop()
        HeroArt(targetUrl = "preview", shownUrl = "preview", onLoaded = {}, onFailed = {}, modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT))
    }
}
