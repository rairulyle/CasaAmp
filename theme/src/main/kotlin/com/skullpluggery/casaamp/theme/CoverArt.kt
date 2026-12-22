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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.pxOrElse
import coil3.toBitmap
import coil3.transform.Transformation
import com.skullpluggery.casaamp.core.theme.Themes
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
private const val HERO_SOLID_TO = 0.3f

/* How much of the height a tall image loses is cut from its top: a face sits in the upper middle. */
private const val HERO_CROP_FROM_TOP = 0.15f

/* An image is never drawn larger than this many times its pixels: a small artist photo would turn soft. */
internal const val HERO_MAX_SCALE = 1.2f
private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 8

/* The hero's box on a browse screen, as fractions of the screen: at its top right. The artwork fills the
   box's width and is cropped to its height. */
const val HERO_WIDTH = 0.6f
const val HERO_HEIGHT = 0.62f

/* Where Home's first shelf and Library's tabs begin, as a fraction of the screen's height. The hero has faded
   out by there, whatever the image's shape, so no artwork shows behind a title, a tab or between cards. */
const val HERO_CONTENT_TOP = 0.5f

/* The collapsed hero, once the first row has scrolled away: the content begins at this fraction of the screen's
   height, and the artwork is gone by there. On a 1080p screen it leaves room for two whole rows of Library's cards. */
const val HERO_COLLAPSED_CONTENT_TOP = 0.295f

/* Collapsed, the artwork begins at this fraction of the screen's width: right of the hero's text and Library's tabs. */
const val HERO_COLLAPSED_LEFT = 0.54f
private const val HERO_COLLAPSED_SOLID_TO = 0.13f
private const val HERO_COLLAPSED_SOLID_FROM_LEFT = 0.78f

/* How a cover melts into the background: beside the lyrics it fades toward the right, centred toward both
   sides; each also fades toward the bottom. */
internal enum class FadeShape { SIDE, CENTRED }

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
   (see heroScale). `targetUrl` is loaded ahead and reported through `onLoaded`; only
   `shownUrl` is drawn, and its crossfade begins in the very frame it becomes shown, so the image changes
   with whatever else changes with it. The first image fades in; with reduce effects every change is at once.
   The bar's items carry their own backing, so the hero is not shaded under them.
   `collapsed`, from 0 to 1, is read only when drawing: past 0 the image is drawn through heroMask, still one draw
   with no layer and no second image, over a smaller part of the screen the further it has collapsed. */
@Composable
fun HeroArt(
    targetUrl: String?,
    shownUrl: String?,
    onLoaded: (url: String) -> Unit,
    modifier: Modifier = Modifier,
    collapsed: () -> Float = { 0f },
) {
    val context = LocalContext.current
    val motion = LocalEffects.current.motion
    val images = remember { Crossfade<HeroImage>(fadeOut = true) }
    val loaded = remember { mutableStateMapOf<String, ImageBitmap>() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val reportLoaded by rememberUpdatedState(onLoaded)
    LaunchedEffect(targetUrl, box) {
        if (targetUrl == null || box == IntSize.Zero) return@LaunchedEffect
        if (targetUrl !in loaded) loaded[targetUrl] = loadHero(context, targetUrl, HeroFade(box.width, box.height)) ?: return@LaunchedEffect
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
                val mask = collapsed().takeIf { it > 0f }?.let(::heroMask)
                images.forEachShown { hero, alpha ->
                    val placed = heroPlacement(hero.image.width.toFloat(), hero.image.height.toFloat(), size.width)
                    val at = IntOffset(placed.left.roundToInt(), 0)
                    val drawn = IntSize(placed.width.roundToInt(), placed.height.roundToInt())
                    if (mask == null) drawImage(hero.image, dstOffset = at, dstSize = drawn, alpha = alpha) else drawMasked(hero, at, drawn, mask, alpha)
                }
            },
    )
}

internal class HeroImage(val url: String, val image: ImageBitmap) {
    val shader by lazy { ImageShader(image) }
}

/* The baked image times the mask, in one shader over the part of the image the mask leaves. It is drawn in the
   image's own pixels, scaled to its place, so the mask's ends are brought into them. */
private fun DrawScope.drawMasked(hero: HeroImage, at: IntOffset, drawn: IntSize, mask: HeroMask, alpha: Float) {
    val across = drawn.width.toFloat() / hero.image.width
    val down = drawn.height.toFloat() / hero.image.height
    val screenHeight = size.height / HERO_HEIGHT
    val x = { fraction: Float -> (fraction * size.width - at.x) / across }
    val y = { fraction: Float -> fraction * screenHeight / down }
    val left = x(mask.goneToLeft).coerceIn(0f, hero.image.width.toFloat())
    val bottom = y(mask.goneBy).coerceAtMost(hero.image.height.toFloat())
    val lower = fadeShader(maskStops, Color.Black, Offset(0f, y(mask.solidTo)), Offset(0f, y(mask.goneBy)))
    val side = fadeShader(maskStops, Color.Black, Offset(x(mask.solidFromLeft), 0f), Offset(x(mask.goneToLeft), 0f))
    val masked = ComposeShader(ComposeShader(hero.shader, lower, PorterDuff.Mode.DST_IN), side, PorterDuff.Mode.DST_IN)
    translate(at.x.toFloat(), at.y.toFloat()) {
        scale(across, down, pivot = Offset.Zero) {
            drawRect(ShaderBrush(masked), topLeft = Offset(left, 0f), size = Size(hero.image.width - left, bottom), alpha = alpha)
        }
    }
}

/* What the collapse takes away from the baked hero: solid from the top to `solidTo` and gone by `goneBy`, as
   fractions of the screen's height; solid from the right to `solidFromLeft` and gone at `goneToLeft`, as fractions
   of the box's width. Not collapsed, both ends lie where the baked image has nothing left to hide, so the mask
   closes in from there without a step. */
internal class HeroMask(val solidTo: Float, val goneBy: Float, val solidFromLeft: Float, val goneToLeft: Float) {
    fun alphaDown(y: Float): Float = alphaAt(maskStops, (y - solidTo) / (goneBy - solidTo))

    fun alphaAcross(x: Float): Float = alphaAt(maskStops, (solidFromLeft - x) / (solidFromLeft - goneToLeft))
}

internal fun heroMask(collapsed: Float) = HeroMask(
    solidTo = lerp(HERO_CONTENT_TOP, HERO_COLLAPSED_SOLID_TO, collapsed),
    goneBy = lerp(HERO_HEIGHT, HERO_COLLAPSED_CONTENT_TOP, collapsed),
    solidFromLeft = lerp(0f, (HERO_COLLAPSED_SOLID_FROM_LEFT - (1 - HERO_WIDTH)) / HERO_WIDTH, collapsed),
    goneToLeft = lerp(-HERO_WIDTH, (HERO_COLLAPSED_LEFT - (1 - HERO_WIDTH)) / HERO_WIDTH, collapsed),
)

private suspend fun loadHero(context: Context, url: String, fade: HeroFade): ImageBitmap? = orNoArtwork {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(fade.boxWidth, fade.boxHeight)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .transformations(fade)
        .build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
}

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
        val faded = fadeHero(Pixels(argb, width, height), placed, boxHeight.toFloat())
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
            val alpha = ((argb ushr 24) * across[i % image.width] * down[i / image.width]).roundToInt()
            (alpha shl 24) or (argb and 0xFFFFFF)
        },
        image.width,
        image.height,
    )
}

/* The box's width, but never past HERO_MAX_SCALE. */
internal fun heroScale(imageWidth: Float, boxWidth: Float): Float = min(boxWidth / imageWidth, HERO_MAX_SCALE)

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

/* The cover's fade, baked into the image: cropped to the shape it is shown in, as ContentScale.Crop would,
   then faded, so the image lines up with the fade wherever it is drawn. */
internal data class CoverFade(val shape: FadeShape) : Transformation() {
    override val cacheKey = "CoverFade($shape)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val aspect = size.width.pxOrElse { input.width }.toFloat() / size.height.pxOrElse { input.height }
        val (width, height) = coverCrop(input.width, input.height, aspect)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, (input.height - height) / 2, width, height)
        val faded = fadeCover(Pixels(argb, width, height), shape)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

internal fun coverCrop(width: Int, height: Int, boxAspect: Float): Pair<Int, Int> =
    min(width, (height * boxAspect).roundToInt()).coerceAtLeast(1) to min(height, (width / boxAspect).roundToInt()).coerceAtLeast(1)

/* The cover's own alpha times the fade at each pixel's centre. */
internal fun fadeCover(image: Pixels, shape: FadeShape): Pixels {
    val across = acrossStops(shape).let { stops -> FloatArray(image.width) { alphaAt(stops, (it + 0.5f) / image.width) } }
    val down = downStops.let { stops -> FloatArray(image.height) { alphaAt(stops, (it + 0.5f) / image.height) } }
    return Pixels(
        IntArray(image.argb.size) { i ->
            val argb = image.argb[i]
            val alpha = ((argb ushr 24) * across[i % image.width] * down[i / image.width]).roundToInt()
            (alpha shl 24) or (argb and 0xFFFFFF)
        },
        image.width,
        image.height,
    )
}

/* How much of the cover shows at `x`, `y` (fractions of its box), as the gradients interpolate their stops. */
internal fun coverFadeAlpha(x: Float, y: Float, shape: FadeShape): Float = alphaAt(acrossStops(shape), x) * alphaAt(downStops, y)

/* Stops as (position, alpha), positions rising. A linear fade ends in a visible line where it meets the
   background; an eased one does not. */
private fun easedStops(solid: Float, gone: Float): List<Pair<Float, Float>> = List(FADE_STOPS + 1) { i ->
    val t = i.toFloat() / FADE_STOPS
    solid + (gone - solid) * t to 1 - t * t * (3 - 2 * t)
}

private fun acrossStops(shape: FadeShape) = when (shape) {
    FadeShape.SIDE -> easedStops(SOLID_TO_RIGHT, GONE_TO_RIGHT)
    FadeShape.CENTRED -> easedStops(SOLID_FROM_LEFT_CENTRED, GONE_TO_LEFT).reversed() + easedStops(SOLID_TO_RIGHT_CENTRED, GONE_TO_RIGHT)
}

private val downStops = easedStops(SOLID_TO_BOTTOM, GONE_TO_BOTTOM)

private val maskStops = easedStops(0f, 1f)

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

/* With no artwork: the fill and a note, drawn through the same fade as a cover in one shader each. */
@Composable
private fun FadedPlaceholder(shape: FadeShape) {
    val colors = CasaTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().drawWithCache {
            val down = fadeShader(downStops, Color.Black, Offset.Zero, Offset(0f, size.height))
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
private fun CoverArtPreview(artUrl: String?) = CasaThemePreview(Themes.vinyl) {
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

@Composable
private fun HeroArtPreview(collapsed: Float) = CasaThemePreview(Themes.vinyl) {
    Box(modifier = Modifier.fillMaxSize()) {
        ThemedBackdrop(browsing = true)
        HeroArt(
            targetUrl = "preview",
            shownUrl = "preview",
            onLoaded = {},
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT),
            collapsed = { collapsed },
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroArtExpandedPreview() = HeroArtPreview(collapsed = 0f)

@Preview(device = "id:tv_1080p")
@Composable
private fun HeroArtCollapsedPreview() = HeroArtPreview(collapsed = 1f)
