package com.skullpluggery.casaamp.theme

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.pxOrElse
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
private const val HERO_SOLID_FROM_LEFT = 0.45f
private const val HERO_GONE_TO_LEFT = 0f
private const val HERO_SOLID_TO_BOTTOM = 0.35f
private const val HERO_GONE_TO_BOTTOM = 0.95f

/* The top bar lies over the hero's top third. There the hero is darkened, baked like its fade, just enough
   for the dimmest text the bar uses (an unselected destination) to keep 4.5:1, and the darkening eases off
   below it. */
internal const val HERO_BAR_BAND = 0.3f
private const val HERO_SHADE_GONE = 0.45f
internal val HERO_BAR_TEXT = Color.White.copy(alpha = 0.7f)
private const val DEFAULT_CROSSFADE_MILLIS = 200
private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 8

/* The hero's box on a browse screen, as fractions of the screen: at its top right. */
const val HERO_WIDTH = 0.6f
const val HERO_HEIGHT = 0.55f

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
   into the image as the cover's fade is: one draw, no layer. The previous image stays until the next has
   loaded, then the two crossfade as the backdrop does (at once with reduce effects). `onShown` gets the url
   of the image that has just loaded. */
@Composable
fun HeroArt(artUrl: String, onShown: (url: String) -> Unit, modifier: Modifier = Modifier) {
    val crossfade = if (LocalEffects.current.motion) CROSSFADE_MILLIS else 0
    HeldArtwork(url = artUrl, fade = CoverFade(FadeShape.HERO), crossfadeMillis = crossfade, onShown = onShown, modifier = modifier)
}

/* Keeps showing the previous track's image until the new one has loaded, then crossfades, so a track
   change never leaves the artwork empty. The image held is kept per fade, so a change between the centred
   and the side cover never shows the other one's fade, nor another track's cover. A track with no artwork
   takes this out of composition, which forgets the held images. */
@Composable
internal fun HeldArtwork(
    url: String,
    modifier: Modifier = Modifier,
    fade: CoverFade? = null,
    crossfadeMillis: Int = DEFAULT_CROSSFADE_MILLIS,
    onShown: (url: String) -> Unit = {},
) {
    val context = LocalContext.current
    val held = remember { mutableStateMapOf<CoverFade?, Held<MemoryCache.Key>>() }
    var lastFade by remember { mutableStateOf<CoverFade?>(null) }
    AsyncImage(
        model = remember(url, fade, crossfadeMillis) {
            ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(heldPlaceholder(held, url, fade, lastFade)).crossfade(crossfadeMillis)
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
                onShown(url)
            }
        },
        modifier = modifier,
    )
}

internal class Held<K>(val url: String, val key: K)

/* A request replaced before it finished can still report success; only the image asked for now counts, or a
   new url would be held, and reported shown, with the old image. */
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
        val width = min(input.width, (input.height * aspect).roundToInt()).coerceAtLeast(1)
        val height = min(input.height, (input.width / aspect).roundToInt()).coerceAtLeast(1)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, (input.height - height) / 2, width, height)
        val faded = fadeCover(Pixels(argb, width, height), shape)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

/* The cover's own alpha times the fade at each pixel's centre. */
internal fun fadeCover(image: Pixels, shape: FadeShape): Pixels {
    val across = acrossStops(shape).let { stops -> FloatArray(image.width) { alphaAt(stops, (it + 0.5f) / image.width) } }
    val down = downStops(shape).let { stops -> FloatArray(image.height) { alphaAt(stops, (it + 0.5f) / image.height) } }
    val keep = if (shape == FadeShape.HERO) barShade(image) else FloatArray(image.height) { 1f }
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

/* Per row, how much of the hero's colour stays: what the bar's text needs over the brightest pixel under it. */
private fun barShade(image: Pixels): FloatArray {
    val brightest = brightestLuminance(image.argb, image.width, image.height, TextRegion(left = 0f, top = 0f, right = 1f, bottom = HERO_BAR_BAND))
    val strength = textShadeFor(brightest, HERO_BAR_TEXT, Color.Black)
    val falloff = easedStops(HERO_BAR_BAND, HERO_SHADE_GONE)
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
        HeroArt(artUrl = "preview", onShown = {}, modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(HERO_WIDTH).fillMaxHeight(HERO_HEIGHT))
    }
}
