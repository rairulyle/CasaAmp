package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import coil3.decode.DataSource
import coil3.toBitmap
import coil3.transform.Transformation
import com.skullpluggery.casaamp.core.image.Placeholder
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/* The surface is blurred at this many pixels on its shorter side, where a wide blur costs little, and then enlarged and
   dithered: stretched from this size at once, the steps between its few dark shades would show as lines. */
internal const val SURFACE_PX = 96
internal const val SURFACE_ENLARGED = 4

/* Three passes of a box this wide each way come close to a Gaussian blur. */
private const val SURFACE_BLUR_RADIUS = 9
private const val SURFACE_BLUR_PASSES = 3

/* The lightest tone (L*) of the surface. The dimmest text color has tone 70 and reads at 4.5:1 up to here, so the text
   needs no shade of its own on any cover. */
internal const val SURFACE_BRIGHTEST_TONE = 26f

/* Behind the system's status bar, whose icons are always white: they read on white artwork too. */
private const val STATUS_SHADE = 0.42f

/* How far down the shade is gone, in heights of the bar: far enough to show no line. */
private const val STATUS_SHADE_REACH = 4f

/* So much of its height at its lower end is melted away so far that a title over it still reads. */
const val COVER_AS_GOOD_AS_GONE = 0.125f

/* Where the cover stands in the window, from the top left corner, as fractions of the window. It melts away toward the
   side that is left for the text, and is gone where it ends. */
@Immutable
data class CoverPlace(val width: Float, val height: Float) {
    internal val melt: FadeShape get() = if (height < 1f) FadeShape.BELOW else FadeShape.BESIDE
}

/* Now playing's cover, over the whole window: the artwork from edge to edge at `place`, melting into a
   surface made of itself, blurred and dark enough for text; on pure black it melts into the black. A null `place` leaves
   only the surface. Both are baked once per track off the main thread, on every Android version alike, so a frame draws
   two images and no blur. They change together, and the previous ones stay until then, also when it is the place that
   changes. `missing` stands at the
   place without artwork, `pictures` gets the melting cover, for one that travels here, and the place is empty while `coverShows` says so. */
@Composable
fun CoverStage(artUrl: String?, place: CoverPlace?, statusBar: Dp, modifier: Modifier = Modifier, missing: Placeholder? = null, pictures: CoverPictures? = null, coverShows: () -> Boolean = { true }) {
    val context = LocalContext.current
    val colors = CasaTheme.colors
    val backdrop = LocalBackdrop.current
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    val images = remember(colors.pureBlack) { Crossfade<StageImages>() }
    var window by remember { mutableStateOf(IntSize.Zero) }
    val retry = rememberImageRetry(artUrl)
    LaunchedEffect(artUrl, place, images, window, retry.askedOn) {
        if (window == IntSize.Zero) return@LaunchedEffect
        val (surface, cover) = if (artUrl == null) null to null else coroutineScope {
            val surface = surfaceFor(colors, place ?: CoverPlace(1f, 1f), window.width.toFloat() / window.height)
                ?.let { async { load(context, artUrl, IntSize(SURFACE_PX, SURFACE_PX), it) } }
            val cover = place?.let { async { load(context, artUrl, it.within(window), CoverFade(it.melt)) } }
            surface?.await() to cover?.await()
        }
        val bare = artUrl == null || if (place == null) surface == null && !colors.pureBlack else cover == null
        retry.failed = bare && artUrl != null
        if (bare && images.above?.keeps(artUrl, place) == true) return@LaunchedEffect
        val melting = cover?.image?.toBitmap()?.asImageBitmap()
        if (place != null) pictures?.melts(artUrl, melting)
        images.begin(
            StageImages(artUrl, window, place, surface?.image?.toBitmap()?.asImageBitmap(), melting, bare),
            crossfade = motion,
            fromNothing = !bare && (cover ?: surface)?.dataSource != DataSource.MEMORY_CACHE,
        )
    }
    RunCrossfade(images)
    Box(
        modifier = modifier.fillMaxSize().onSizeChanged { window = it }.graphicsLayer().drawWithCache {
            val whole = IntSize(size.width.roundToInt(), size.height.roundToInt())
            val statusShade = statusBar.toPx().takeIf { it > 0f }?.let(::statusShade)
            onDrawBehind {
                images.forEachShown { shown, strength ->
                    asOne(strength) {
                        when {
                            shown.surface != null -> drawImage(shown.surface, dstSize = whole)
                            shown.bare && paintBackdrop(backdrop, Offset.Zero) -> Unit
                            else -> drawRect(colors.background)
                        }
                        /* In a window of another shape the cover would be stretched; the surface does not show it. */
                        if (shown.place == null || shown.window != whole) return@asOne
                        if (shown.bare && missing != null && coverShows()) drawPlaceholder(missing, shown.place.melt, IntRect(IntOffset.Zero, shown.place.within(whole)), colors)
                        if (shown.cover == null) return@asOne
                        if (coverShows()) drawImage(shown.cover, dstOffset = IntOffset.Zero, dstSize = shown.place.within(whole))
                        statusShade?.let { drawRect(it, size = size.copy(height = statusBar.toPx() * STATUS_SHADE_REACH)) }
                    }
                }
            }
        },
    )
}

/* One track's picture over the whole window, opaque, at the place it was baked for. A `bare` one is of a track without
   artwork, or whose artwork cannot be loaded: the placeholder on the backdrop. */
private class StageImages(val url: String?, val window: IntSize, val place: CoverPlace?, val surface: ImageBitmap?, val cover: ImageBitmap?, val bare: Boolean) {
    /* Artwork that shows is not given up for a placeholder when it cannot be loaded again. */
    fun keeps(url: String?, place: CoverPlace?) = this.url == url && (!bare || this.place == place)
}

/* Two images faded one after the other would let what is behind both through twice, and a change between two bright covers
   would go dark halfway. */
internal inline fun DrawScope.asOne(strength: Float, blend: BlendMode = BlendMode.SrcOver, draw: DrawScope.() -> Unit) {
    if (strength <= 0f) return
    if (strength < 1f) drawContext.canvas.saveLayer(size.toRect(), Paint().apply { alpha = strength; blendMode = blend })
    draw()
    if (strength < 1f) drawContext.canvas.restore()
}

private fun CoverPlace.within(window: IntSize) = IntSize((window.width * width).roundToInt(), (window.height * height).roundToInt())

private fun statusShade(bar: Float): Brush {
    val stops = easedStops(solid = 0f, gone = 1f).map { (at, alpha) -> at to Color.Black.copy(alpha = STATUS_SHADE * alpha) }
    return Brush.verticalGradient(*stops.toTypedArray(), startY = 0f, endY = bar * STATUS_SHADE_REACH)
}

/* Pure black keeps its promise under the text: its pixels stay off. */
internal fun surfaceFor(colors: CasaColors, place: CoverPlace, aspect: Float): CoverSurface? = CoverSurface(place, aspect).takeUnless { colors.pureBlack }

/* What the cover melts into, baked from a small copy of it for a window of this shape. */
internal data class CoverSurface(val place: CoverPlace, val aspect: Float) : Transformation() {
    override val cacheKey = "CoverSurface(${place.width},${place.height},$aspect)"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val argb = IntArray(input.width * input.height)
        input.getPixels(argb, 0, input.width, 0, 0, input.width, input.height)
        val surface = bakeSurface(Pixels(argb, input.width, input.height), place, aspect)
        return Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888).apply { setPixels(surface.argb, 0, surface.width, 0, 0, surface.width, surface.height) }
    }
}

/* The cover as it is cropped at its place, turning back at its end to fill the rest of the window, so the blurred picture
   lines up with the sharp one over it. */
internal fun bakeSurface(cover: Pixels, place: CoverPlace, aspect: Float): Pixels {
    val width = if (aspect < 1f) SURFACE_PX else (SURFACE_PX * aspect).roundToInt()
    val height = if (aspect < 1f) (SURFACE_PX / aspect).roundToInt() else SURFACE_PX
    val (cropWidth, cropHeight) = coverCrop(cover.width, cover.height, aspect * place.width / place.height)
    val left = (cover.width - cropWidth) / 2
    val top = ((cover.height - cropHeight) * cropFromTop(place.melt)).roundToInt()
    val columns = IntArray(width) { left + (mirrored((it + 0.5f) / width / place.width) * cropWidth).toInt().coerceAtMost(cropWidth - 1) }
    val rows = IntArray(height) { top + (mirrored((it + 0.5f) / height / place.height) * cropHeight).toInt().coerceAtMost(cropHeight - 1) }
    val channels = listOf(16, 8, 0).map { shift ->
        val values = FloatArray(width * height) { i ->
            val argb = cover.argb[rows[i / width] * cover.width + columns[i % width]]
            (argb shr shift and 0xFF) * (argb ushr 24) / 255f
        }
        blurred(values, width, height)
    }
    toneDown(channels)
    return enlarged(channels, width, height)
}

/* Each point between the four nearest. */
private fun enlarged(channels: List<FloatArray>, width: Int, height: Int): Pixels {
    val wide = width * SURFACE_ENLARGED
    val high = height * SURFACE_ENLARGED
    return Pixels(
        IntArray(wide * high) { i ->
            val x = ((i % wide + 0.5f) / SURFACE_ENLARGED - 0.5f).coerceIn(0f, width - 1f)
            val y = ((i / wide + 0.5f) / SURFACE_ENLARGED - 0.5f).coerceIn(0f, height - 1f)
            val left = x.toInt().coerceAtMost(width - 2)
            val top = y.toInt().coerceAtMost(height - 2)
            channels.fold(0xFF) { argb, values ->
                val above = values[top * width + left] * (1 - x + left) + values[top * width + left + 1] * (x - left)
                val below = values[(top + 1) * width + left] * (1 - x + left) + values[(top + 1) * width + left + 1] * (x - left)
                (argb shl 8) or dithered(above * (1 - y + top) + below * (y - top), i % wide, i / wide)
            }
        },
        wide,
        high,
    )
}

/* 0 to 1 and back again, over and over. */
internal fun mirrored(at: Float): Float = 1 - abs(at.mod(2f) - 1)

private fun blurred(values: FloatArray, width: Int, height: Int): FloatArray = (1..SURFACE_BLUR_PASSES).fold(values) { image, _ ->
    boxBlurred(boxBlurred(image, lines = height, length = width, step = 1, lineStep = width), lines = width, length = height, step = width, lineStep = 1)
}

/* Each value becomes the mean of its neighbors along the line, the line's ends going on past it. */
private fun boxBlurred(values: FloatArray, lines: Int, length: Int, step: Int, lineStep: Int): FloatArray {
    val result = FloatArray(values.size)
    val window = SURFACE_BLUR_RADIUS * 2 + 1
    repeat(lines) { line ->
        val at = { i: Int -> values[line * lineStep + i.coerceIn(0, length - 1) * step] }
        var sum = (-SURFACE_BLUR_RADIUS..SURFACE_BLUR_RADIUS).sumOf { at(it).toDouble() }
        repeat(length) { i ->
            result[line * lineStep + i * step] = (sum / window).toFloat()
            sum += at(i + SURFACE_BLUR_RADIUS + 1) - at(i - SURFACE_BLUR_RADIUS)
        }
    }
    return result
}

/* Dark tones stay nearly as they are and bright ones near the lightest allowed, so light and dark still tell apart. */
internal fun surfaceTone(tone: Float): Float = SURFACE_BRIGHTEST_TONE * (1 - exp(-tone / SURFACE_BRIGHTEST_TONE))

/* Every color to its surface tone, in place: its light is scaled, which keeps its hue. */
private fun toneDown(channels: List<FloatArray>) = channels[0].indices.forEach { i ->
    val light = FloatArray(3) { linear(channels[it][i] / 255) }
    val luminance = 0.2126f * light[0] + 0.7152f * light[1] + 0.0722f * light[2]
    val scale = if (luminance > 0f) luminanceOf(surfaceTone(toneOf(luminance))) / luminance else 0f
    channels.forEachIndexed { channel, values -> values[i] = (encoded(light[channel] * scale) * 255).coerceIn(0f, 255f) }
}

private const val TONE_LINEAR_BELOW = 8f
private const val TONE_SLOPE = 903.2963f

private fun toneOf(luminance: Float) = (116 * cbrt(luminance) - 16).takeIf { it > TONE_LINEAR_BELOW } ?: (luminance * TONE_SLOPE)

private fun luminanceOf(tone: Float) = if (tone > TONE_LINEAR_BELOW) ((tone + 16) / 116).pow(3) else tone / TONE_SLOPE

private fun linear(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

private fun encoded(v: Float) = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1 / 2.4f) - 0.055f
