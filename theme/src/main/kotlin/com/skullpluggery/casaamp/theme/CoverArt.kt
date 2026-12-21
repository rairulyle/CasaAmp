package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.pxOrElse
import coil3.toBitmap
import coil3.transform.Transformation
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.min
import kotlin.math.roundToInt

private const val SOLID_TO_RIGHT = 0.5f
private const val GONE_TO_RIGHT = 0.98f
private const val SOLID_FROM_LEFT_CENTRED = 0.3f
private const val SOLID_TO_RIGHT_CENTRED = 0.7f
private const val GONE_TO_LEFT = 0.02f
private const val SOLID_TO_BOTTOM = 0.52f
private const val GONE_TO_BOTTOM = 0.92f
private const val HERO_SOLID_FROM_LEFT = 0.4f
private const val HERO_GONE_TO_LEFT = 0f
private const val HERO_SOLID_TO_BOTTOM = 0.57f
private const val HERO_GONE_TO_BOTTOM = 1f

/* Under the top bar's band on the screen a bright hero is darkened a little, baked like its fade: the bar's
   items carry their own dark backing, so the shade only takes the glare off, and the cover still reads as
   itself under the bar. It eases off over half a band more. */
private const val HERO_SHADE_EASE = 1.5f
internal const val HERO_SHADE_MAX = 0.25f
private val heroShadeText = Color.White.copy(alpha = 0.7f)

/* An image is never drawn larger than this many times its pixels: a small artist photo would turn soft. */
internal const val HERO_MAX_SCALE = 1.2f
private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 8

/* The hero's box on a browse screen, as fractions of the screen: at its top right. The artwork stands at the
   box's right edge at its full height, whole and square for a cover; the backdrop fills the rest. */
const val HERO_WIDTH = 0.6f
const val HERO_HEIGHT = 0.78f

/* How a cover melts into the background: beside the lyrics it fades toward the right, centred toward both
   sides, as a browse screen's hero toward the left; each also fades toward the bottom. */
internal enum class FadeShape { SIDE, CENTRED, HERO }

/* The artwork with no edges: it fades out toward the right (both sides when `centred`) and the bottom into
   the background. The fade is baked into the image once per track, off the main thread, so a frame draws
   the cover as one image, with no layer. */
@Composable
internal fun CoverArt(artUrl: String?, modifier: Modifier = Modifier, centred: Boolean = false) {
    val shape = if (centred) FadeShape.CENTRED else FadeShape.SIDE
    Box(modifier = modifier) {
        if (artUrl == null) FadedPlaceholder(shape) else HeldArtwork(url = artUrl, fade = CoverFade(shape), modifier = Modifier.fillMaxSize())
    }
}

/* The focused item's artwork behind a browse screen, fading to nothing toward the left and the bottom, baked
   into the image as the cover's fade is: one draw at rest, no layer. Each image stands at the box's top right
   at its own size (see heroScale). `targetUrl` is loaded ahead and reported through `onLoaded`; only
   `shownUrl` is drawn, and its crossfade begins in the very frame it becomes shown, so the image changes
   with whatever else changes with it. The first image fades in; with reduce effects every change is at once.
   `barBand` is how far down the screen the top bar reaches, for the shade baked under it. */
@Composable
fun HeroArt(targetUrl: String?, shownUrl: String?, barBand: Dp, onLoaded: (url: String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val motion = LocalEffects.current.motion
    val band = with(LocalDensity.current) { barBand.toPx() }
    val images = remember { Crossfade<HeroImage>(fadeOut = true) }
    val loaded = remember { mutableStateMapOf<String, ImageBitmap>() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val reportLoaded by rememberUpdatedState(onLoaded)
    LaunchedEffect(targetUrl, box) {
        if (targetUrl == null || box == IntSize.Zero) return@LaunchedEffect
        if (targetUrl !in loaded) loaded[targetUrl] = loadHero(context, targetUrl, HeroFade(box.width, box.height, band.roundToInt())) ?: return@LaunchedEffect
        reportLoaded(targetUrl)
    }
    SideEffect {
        val image = shownUrl?.let(loaded::get)
        when {
            shownUrl == null -> images.clear()
            image != null && images.above?.url != shownUrl -> images.begin(HeroImage(shownUrl, image), crossfade = motion, fromNothing = true)
        }
        loaded.keys.retainAll(setOfNotNull(targetUrl, shownUrl, images.below?.url))
    }
    LaunchedEffect(images.above) { images.above?.let { images.run(it) } }
    Box(
        modifier = modifier
            .onSizeChanged { box = it }
            .drawBehind {
                images.forEachShown { hero, alpha ->
                    val scale = heroScale(hero.image.width.toFloat(), hero.image.height.toFloat(), size.width, size.height)
                    val width = (hero.image.width * scale).roundToInt()
                    val height = (hero.image.height * scale).roundToInt()
                    drawImage(hero.image, dstOffset = IntOffset(size.width.roundToInt() - width, 0), dstSize = IntSize(width, height), alpha = alpha)
                }
            },
    )
}

internal class HeroImage(val url: String, val image: ImageBitmap)

private suspend fun loadHero(context: Context, url: String, fade: HeroFade): ImageBitmap? = orNoArtwork {
    val request = ImageRequest.Builder(context).data(url).size(coil3.size.Size.ORIGINAL).transformations(fade).build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
}

/* The hero's fade and the bar's shade, baked for a box of this size on screen and a bar reaching `barBand`
   pixels down it: the image keeps its shape, and the shade covers the rows the bar lies over once drawn. */
internal data class HeroFade(val boxWidth: Int, val boxHeight: Int, val barBand: Int) : Transformation() {
    override val cacheKey = "HeroFade($boxWidth,$boxHeight,$barBand)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val width = input.width
        val height = input.height
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, 0, 0, width, height)
        val scale = heroScale(width.toFloat(), height.toFloat(), boxWidth.toFloat(), boxHeight.toFloat())
        val faded = fadeCover(Pixels(argb, width, height), FadeShape.HERO, heroBarRows(barBand.toFloat(), scale))
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

/* How many of the image's rows the bar lies over once the image is drawn at `scale`. */
internal fun heroBarRows(barBandPx: Float, scale: Float): Float = barBandPx / scale

/* How much of the hero shows at a point of a screen of this size, for an image of this size. */
internal fun heroAlphaOnScreen(x: Float, y: Float, screenWidth: Float, screenHeight: Float, imageWidth: Float, imageHeight: Float): Float {
    val scale = heroScale(imageWidth, imageHeight, screenWidth * HERO_WIDTH, screenHeight * HERO_HEIGHT)
    val width = imageWidth * scale
    val height = imageHeight * scale
    val left = screenWidth - width
    if (x < left || y > height) return 0f
    return coverFadeAlpha((x - left) / width, y / height, FadeShape.HERO)
}

/* By the box's height, so a cover is drawn whole; a very wide image by the box's width; never past
   HERO_MAX_SCALE. */
internal fun heroScale(imageWidth: Float, imageHeight: Float, boxWidth: Float, boxHeight: Float): Float =
    minOf(boxHeight / imageHeight, boxWidth / imageWidth, HERO_MAX_SCALE)

/* Keeps showing the previous track's image until the new one has loaded, then crossfades, so a track
   change never leaves the artwork empty. The image held is kept per fade, so a change between the centred
   and the side cover never shows the other one's fade, nor another track's cover. A track with no artwork
   takes this out of composition, which forgets the held images. */
@Composable
internal fun HeldArtwork(
    url: String,
    modifier: Modifier = Modifier,
    fade: CoverFade? = null,
) {
    val context = LocalContext.current
    val held = remember { mutableStateMapOf<CoverFade?, Held<MemoryCache.Key>>() }
    var lastFade by remember { mutableStateOf<CoverFade?>(null) }
    AsyncImage(
        model = remember(url, fade) {
            ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(heldPlaceholder(held, url, fade, lastFade)).crossfade(true)
                .apply { fade?.let { transformations(it) } }
                .build()
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { result ->
            val loaded = result.result.request.data
            if (successFor(loaded, url)) {
                result.result.memoryCacheKey?.let { held[fade] = Held(url, it) }
                lastFade = fade
            }
        },
        modifier = modifier,
    )
}

internal class Held<K>(val url: String, val key: K)

/* A request replaced before it finished can still report success; only the image asked for now counts, or a
   new url would be held with the old image. */
internal fun successFor(loaded: Any?, asked: String): Boolean = loaded == asked

/* The image to hold while `url` loads with `fade`: this fade's last image if it shows the same track (the
   arrangement changed back), or if this fade was the last one shown (the track changed). Otherwise nothing. */
internal fun <K> heldPlaceholder(held: Map<CoverFade?, Held<K>>, url: String, fade: CoverFade?, lastFade: CoverFade?): K? {
    val mine = held[fade] ?: return null
    return mine.key.takeIf { mine.url == url || fade == lastFade }
}

/* The cover's fade, baked into the image: cropped to the shape it is shown in, as ContentScale.Crop would
   (a hero keeps the whole image), then faded, so the image lines up with the fade wherever it is drawn. */
internal data class CoverFade(val shape: FadeShape) : Transformation() {
    override val cacheKey = "CoverFade($shape)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val aspect = size.width.pxOrElse { input.width }.toFloat() / size.height.pxOrElse { input.height }
        val (width, height) = coverCrop(input.width, input.height, aspect, shape)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, (input.height - height) / 2, width, height)
        val faded = fadeCover(Pixels(argb, width, height), shape)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

internal fun coverCrop(width: Int, height: Int, boxAspect: Float, shape: FadeShape): Pair<Int, Int> =
    if (shape == FadeShape.HERO) {
        width to height
    } else {
        min(width, (height * boxAspect).roundToInt()).coerceAtLeast(1) to min(height, (width / boxAspect).roundToInt()).coerceAtLeast(1)
    }

/* The cover's own alpha times the fade at each pixel's centre. */
internal fun fadeCover(image: Pixels, shape: FadeShape, barRows: Float = 0f): Pixels {
    val across = acrossStops(shape).let { stops -> FloatArray(image.width) { alphaAt(stops, (it + 0.5f) / image.width) } }
    val down = downStops(shape).let { stops -> FloatArray(image.height) { alphaAt(stops, (it + 0.5f) / image.height) } }
    val keep = if (shape == FadeShape.HERO) barShade(image, barRows) else FloatArray(image.height) { 1f }
    return Pixels(
        IntArray(image.argb.size) { i ->
            val argb = image.argb[i]
            val row = i / image.width
            val alpha = ((argb ushr 24) * across[i % image.width] * down[row]).roundToInt()
            (alpha shl 24) or darkened(argb, keep[row])
        },
        image.width,
        image.height,
    )
}

/* Per row, how much of the hero's colour stays: under the bar's `barRows`, as much shade as dim text would want
   over the brightest pixel there, but never more than HERO_SHADE_MAX; easing off below. */
private fun barShade(image: Pixels, barRows: Float): FloatArray {
    if (barRows <= 0f) return FloatArray(image.height) { 1f }
    val band = (barRows / image.height).coerceAtMost(1f)
    val brightest = brightestLuminance(image.argb, image.width, image.height, TextRegion(left = 0f, top = 0f, right = 1f, bottom = band))
    val strength = textShadeFor(brightest, heroShadeText, Color.Black).coerceAtMost(HERO_SHADE_MAX)
    val falloff = easedStops(band, (band * HERO_SHADE_EASE).coerceAtMost(1f))
    return FloatArray(image.height) { 1 - strength * alphaAt(falloff, (it + 0.5f) / image.height) }
}

private fun darkened(argb: Int, keep: Float): Int {
    if (keep >= 1f) return argb and 0xFFFFFF
    val channel = { shift: Int -> ((argb shr shift and 0xFF) * keep).toInt() shl shift }
    return channel(16) or channel(8) or channel(0)
}

/* How much of the cover shows at `x`, `y` (fractions of its box), as the gradients interpolate their stops. */
internal fun coverFadeAlpha(x: Float, y: Float, shape: FadeShape): Float = alphaAt(acrossStops(shape), x) * alphaAt(downStops(shape), y)

/* Stops as (position, alpha), positions rising. A linear fade ends in a visible line where it meets the
   background; an eased one does not. */
private fun easedStops(solid: Float, gone: Float): List<Pair<Float, Float>> = List(FADE_STOPS + 1) { i ->
    val t = i.toFloat() / FADE_STOPS
    solid + (gone - solid) * t to 1 - t * t * (3 - 2 * t)
}

private fun acrossStops(shape: FadeShape) = when (shape) {
    FadeShape.SIDE -> easedStops(SOLID_TO_RIGHT, GONE_TO_RIGHT)
    FadeShape.CENTRED -> easedStops(SOLID_FROM_LEFT_CENTRED, GONE_TO_LEFT).reversed() + easedStops(SOLID_TO_RIGHT_CENTRED, GONE_TO_RIGHT)
    FadeShape.HERO -> easedStops(HERO_SOLID_FROM_LEFT, HERO_GONE_TO_LEFT).reversed()
}

private fun downStops(shape: FadeShape) =
    if (shape == FadeShape.HERO) easedStops(HERO_SOLID_TO_BOTTOM, HERO_GONE_TO_BOTTOM) else easedStops(SOLID_TO_BOTTOM, GONE_TO_BOTTOM)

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

/* With no artwork: the fill and a note, drawn through the same fade as a cover in one shader each. */
@Composable
private fun FadedPlaceholder(shape: FadeShape) {
    val colors = CasaTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().drawWithCache {
            val down = fadeShader(downStops(shape), Color.Black, Offset.Zero, Offset(0f, size.height))
            val brush = { color: Color ->
                ShaderBrush(ComposeShader(fadeShader(acrossStops(shape), color, Offset.Zero, Offset(size.width, 0f)), down, PorterDuff.Mode.DST_IN))
            }
            val fill = brush(colors.fill)
            val note = brush(colors.textTertiary)
            val side = min(size.width, size.height) * PLACEHOLDER_ICON_FRACTION
            onDrawBehind {
                drawRect(fill)
                translate((size.width - side) / 2, (size.height - side) / 2) {
                    scale(side / noteViewport, pivot = Offset.Zero) {
                        drawPath(notePath, note)
                    }
                }
            }
        },
    )
}

private val noteViewport by lazy { Icons.Rounded.MusicNote.viewportWidth }

private val notePath by lazy {
    Path().apply { Icons.Rounded.MusicNote.root.filterIsInstance<VectorPath>().forEach { addPath(it.pathData.toPath()) } }
}

@Composable
private fun CoverArtPreview(artUrl: String?) = CasaThemePreview(Themes.glass) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop(browsing = false)
        CoverArt(artUrl = artUrl, modifier = Modifier.fillMaxHeight().fillMaxWidth(0.52f))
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
private fun HeroArtPreview() = CasaThemePreview(Themes.glass) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop(browsing = true)
        HeroArt(targetUrl = "preview", shownUrl = "preview", barBand = Dp(0f), onLoaded = {}, modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT))
    }
}
