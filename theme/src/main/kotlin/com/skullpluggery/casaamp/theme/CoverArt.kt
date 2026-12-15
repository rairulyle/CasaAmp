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
private const val PLACEHOLDER_ICON_FRACTION = 0.3f
private const val FADE_STOPS = 8

/* The artwork with no edges: it fades out toward the right (both sides when `centred`) and the bottom into
   the background. The fade is baked into the image once per track, off the main thread, so a frame draws
   the cover as one image, with no layer. */
@Composable
internal fun CoverArt(artUrl: String?, modifier: Modifier = Modifier, centred: Boolean = false) {
    Box(modifier = modifier) {
        if (artUrl == null) FadedPlaceholder(centred) else HeldArtwork(url = artUrl, fade = CoverFade(centred), modifier = Modifier.fillMaxSize())
    }
}

/* Keeps showing the previous track's image until the new one has loaded, then crossfades, so a track
   change never leaves the artwork empty. The image held is kept per fade, so a change between the centred
   and the side cover never shows the other one's fade, nor another track's cover. A track with no artwork
   takes this out of composition, which forgets the held images. */
@Composable
internal fun HeldArtwork(url: String, modifier: Modifier = Modifier, fade: CoverFade? = null) {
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
            result.result.memoryCacheKey?.let { held[fade] = Held(url, it) }
            lastFade = fade
        },
        modifier = modifier,
    )
}

internal class Held<K>(val url: String, val key: K)

/* The image to hold while `url` loads with `fade`: this fade's last image if it shows the same track (the
   arrangement changed back), or if this fade was the last one shown (the track changed). Otherwise nothing. */
internal fun <K> heldPlaceholder(held: Map<CoverFade?, Held<K>>, url: String, fade: CoverFade?, lastFade: CoverFade?): K? {
    val mine = held[fade] ?: return null
    return mine.key.takeIf { mine.url == url || fade == lastFade }
}

/* The cover's fade, baked into the image: cropped to the shape it is shown in, as ContentScale.Crop would,
   then faded, so the image lines up with the fade wherever it is drawn. */
internal data class CoverFade(val centred: Boolean) : Transformation() {
    override val cacheKey = "CoverFade(centred=$centred)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val shape = size.width.pxOrElse { input.width }.toFloat() / size.height.pxOrElse { input.height }
        val width = min(input.width, (input.height * shape).roundToInt()).coerceAtLeast(1)
        val height = min(input.height, (input.width / shape).roundToInt()).coerceAtLeast(1)
        val argb = IntArray(width * height)
        input.getPixels(argb, 0, width, (input.width - width) / 2, (input.height - height) / 2, width, height)
        val faded = fadeCover(Pixels(argb, width, height), centred)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(faded.argb, 0, width, 0, 0, width, height) }
    }
}

/* The cover's own alpha times the fade at each pixel's centre. */
internal fun fadeCover(image: Pixels, centred: Boolean): Pixels {
    val across = acrossStops(centred).let { stops -> FloatArray(image.width) { alphaAt(stops, (it + 0.5f) / image.width) } }
    val down = FloatArray(image.height) { alphaAt(downStops, (it + 0.5f) / image.height) }
    return Pixels(
        IntArray(image.argb.size) { i ->
            val argb = image.argb[i]
            (((argb ushr 24) * across[i % image.width] * down[i / image.width]).roundToInt() shl 24) or (argb and 0xFFFFFF)
        },
        image.width,
        image.height,
    )
}

/* How much of the cover shows at `x`, `y` (fractions of its box), as the gradients interpolate their stops. */
internal fun coverFadeAlpha(x: Float, y: Float, centred: Boolean): Float = alphaAt(acrossStops(centred), x) * alphaAt(downStops, y)

/* Stops as (position, alpha), positions rising. A linear fade ends in a visible line where it meets the
   background; an eased one does not. */
private fun easedStops(solid: Float, gone: Float): List<Pair<Float, Float>> = List(FADE_STOPS + 1) { i ->
    val t = i.toFloat() / FADE_STOPS
    solid + (gone - solid) * t to 1 - t * t * (3 - 2 * t)
}

private fun acrossStops(centred: Boolean) =
    if (centred) easedStops(SOLID_FROM_LEFT_CENTRED, GONE_TO_LEFT).reversed() + easedStops(SOLID_TO_RIGHT_CENTRED, GONE_TO_RIGHT) else easedStops(SOLID_TO_RIGHT, GONE_TO_RIGHT)

private val downStops = easedStops(SOLID_TO_BOTTOM, GONE_TO_BOTTOM)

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
private fun FadedPlaceholder(centred: Boolean) {
    val colors = CasaTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().drawWithCache {
            val down = fadeShader(downStops, Color.Black, Offset.Zero, Offset(0f, size.height))
            val brush = { color: Color ->
                ShaderBrush(ComposeShader(fadeShader(acrossStops(centred), color, Offset.Zero, Offset(size.width, 0f)), down, PorterDuff.Mode.DST_IN))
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
