package com.skullpluggery.casaamp.ui.common.effects

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.size.Size
import coil3.toBitmap
import coil3.transform.Transformation
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val ART_PX = 80
private const val SOFT_PX = 320
private const val BLUR_PASSES = 3
private const val BLUR_RADIUS_FRACTION = 0.08f
private const val SMOOTH_RADIUS = 4
private const val CHANNELS = 4
private const val CROSSFADE_MILLIS = 600
private const val DIM_MILLIS = 500
private const val DRIFT_PERIOD_NANOS = 40_000_000_000L
private const val DRIFT_PAUSE_MILLIS = 70L
private const val DRIFT_BASE_SCALE = 1.12f
private const val DRIFT_SCALE_SWING = 0.04f
private const val DRIFT_PAN = 0.03f
private const val TWO_PI = (2 * PI).toFloat()

/* Over the softened art: the mockup's left-to-right shade combined with the screen's dim level in one fill.
   At now playing's dim it keeps the right half (lyrics, side buttons, the vinyl layout's details) at least
   60% black. */
private val shadeColor = Color(0xFF06060C)
private val shadeStops = floatArrayOf(0f, 0.55f, 1f)
private val shadeAlphas = floatArrayOf(0.05f, 0.42f, 0.5f)
private val neutralTop = Color(0xFF1B1B24)

/* `drifting` moves the image slowly; at rest nothing here redraws. */
@Composable
fun ArtBackground(artUrl: String?, dim: Float, drifting: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val art by produceState<ImageBitmap?>(initialValue = null, artUrl) {
        value = artUrl?.let { loadSoftArt(context, it) }
    }
    ArtBackdrop(art = art, dim = dim, drifting = drifting, modifier = modifier)
}

@Composable
internal fun ArtBackdrop(art: ImageBitmap?, dim: Float, drifting: Boolean = false, modifier: Modifier = Modifier) {
    val layers = remember { ArtLayers() }
    LaunchedEffect(art) { layers.show(art) }
    val dimLevel by animateFloatAsState(dim, tween(DIM_MILLIS), label = "backgroundDim")
    val drift = rememberDriftPhase(drifting)
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val angle = drift.floatValue * TWO_PI
                    val scale = DRIFT_BASE_SCALE + DRIFT_SCALE_SWING * sin(angle)
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * DRIFT_PAN * cos(angle)
                    translationY = size.height * DRIFT_PAN * sin(angle)
                }
                .drawWithCache {
                    val neutral = Brush.linearGradient(listOf(neutralTop, CasaColors.background), Offset.Zero, Offset(size.width, size.height))
                    onDrawBehind {
                        val below = layers.below
                        val above = layers.above
                        val fade = layers.fade.value
                        if (below == null && (above == null || fade < 1f)) drawRect(neutral)
                        below?.let { drawCropped(it, 1f) }
                        if (above != null) drawCropped(above, fade) else if (below != null) drawRect(neutral, alpha = fade)
                    }
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val shade = shadeOver(dimLevel)
                    onDrawBehind { drawRect(shade) }
                },
        )
    }
}

/* Rebuilt only while the dim animates, between destinations. */
private fun shadeOver(dim: Float): Brush = Brush.horizontalGradient(
    *Array(shadeStops.size) { i -> shadeStops[i] to shadeColor.copy(alpha = 1 - (1 - dim) * (1 - shadeAlphas[i])) },
)

/* At most two images are alive: the one fading in and the one under it. A change during a fade keeps
   whichever of the two shows more. */
@Stable
private class ArtLayers {
    var below by mutableStateOf<ImageBitmap?>(null)
    var above by mutableStateOf<ImageBitmap?>(null)
    val fade = Animatable(1f)

    suspend fun show(next: ImageBitmap?) {
        if (next === above) return
        if (fade.value >= 0.5f) below = above
        above = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(CROSSFADE_MILLIS))
        below = null
    }
}

/* Drift steps about 12 times a second, sleeping between steps instead of waking every frame: a step moves
   the soft image by about a pixel, and every frame not drawn is GPU time the TV box keeps. */
@Composable
private fun rememberDriftPhase(motion: Boolean): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    if (motion) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                delay(DRIFT_PAUSE_MILLIS)
                withFrameNanos { now ->
                    phase.floatValue = (phase.floatValue + (now - last).toFloat() / DRIFT_PERIOD_NANOS) % 1f
                    last = now
                }
            }
        }
    }
    return phase
}

private fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float) {
    val scale = max(size.width / image.width, size.height / image.height)
    val srcWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val srcHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcWidth) / 2, (image.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

private suspend fun loadSoftArt(context: Context, url: String): ImageBitmap? {
    val request = ImageRequest.Builder(context).data(url).size(ART_PX).transformations(SoftenArt).build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
    return result?.image?.toBitmap()?.asImageBitmap()
}

/* Blurred once on the CPU at 80 px, so the background needs no live blur to read as soft colour, then
   enlarged to 320 px and smoothed: stretched straight from 80 px, bilinear filtering shows stripes. */
private object SoftenArt : Transformation() {
    override val cacheKey = "casaamp.softenArt.320"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val radius = (max(input.width, input.height) * BLUR_RADIUS_FRACTION).roundToInt().coerceAtLeast(1)
        val soft = blurred(input, radius, BLUR_PASSES)
        val large = Bitmap.createScaledBitmap(soft, SOFT_PX, SOFT_PX * input.height / input.width, true)
        return blurred(large, SMOOTH_RADIUS, BLUR_PASSES)
    }

    private fun blurred(bitmap: Bitmap, radius: Int, passes: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val result = (1..passes).fold(pixels) { acc, _ -> boxBlur(acc, width, height, radius) }
        return Bitmap.createBitmap(result, width, height, Bitmap.Config.ARGB_8888)
    }
}

/* One horizontal and one vertical box pass with edge pixels repeated; three in a row approach a gaussian.
   Plain loops: this runs over every pixel of every pass, and a lambda or range iterator per pixel would
   allocate about a million objects per track change. */
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val sums = IntArray(CHANNELS)
    val horizontal = IntArray(pixels.size)
    for (y in 0 until height) blurLine(pixels, horizontal, y * width, 1, width, radius, sums)
    val result = IntArray(pixels.size)
    for (x in 0 until width) blurLine(horizontal, result, x, width, height, radius, sums)
    return result
}

private fun blurLine(source: IntArray, target: IntArray, start: Int, step: Int, length: Int, radius: Int, sums: IntArray) {
    val window = 2 * radius + 1
    sums.fill(0)
    for (i in -radius..radius) addChannels(sums, source[start + i.coerceIn(0, length - 1) * step], 1)
    for (i in 0 until length) {
        var argb = 0
        for (c in 0 until CHANNELS) argb = argb or ((sums[c] + window / 2) / window shl (24 - 8 * c))
        target[start + i * step] = argb
        addChannels(sums, source[start + (i - radius).coerceIn(0, length - 1) * step], -1)
        addChannels(sums, source[start + (i + radius + 1).coerceIn(0, length - 1) * step], 1)
    }
}

private fun addChannels(sums: IntArray, argb: Int, sign: Int) {
    for (c in 0 until CHANNELS) sums[c] += sign * ((argb ushr (24 - 8 * c)) and 0xFF)
}

internal fun previewArt(from: Int, to: Int): ImageBitmap {
    val pixels = IntArray(ART_PX * ART_PX) { i ->
        val t = (i % ART_PX + i / ART_PX) / (2f * (ART_PX - 1))
        (0 until 3).fold(0xFF shl 24) { argb, c ->
            val shift = 16 - 8 * c
            val channel = ((from shr shift and 0xFF) * (1 - t) + (to shr shift and 0xFF) * t).roundToInt()
            argb or (channel shl shift)
        }
    }
    return Bitmap.createBitmap(pixels, ART_PX, ART_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun WithPreviewArt(content: @Composable () -> Unit) {
    val art = remember { previewArt(0x3730A3, 0xF97316).asAndroidBitmap().asImage() }
    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { art }, content = content)
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundBrightPreview() = ArtBackdrop(art = previewArt(0xFFF4C0, 0x7FD8FF), dim = 0.35f)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundDarkPreview() = ArtBackdrop(art = previewArt(0x1A0B2E, 0x3B1020), dim = 0.35f)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundBrowsePreview() = ArtBackdrop(art = previewArt(0xF97316, 0x312E81), dim = 0.7f)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundNoArtPreview() = ArtBackdrop(art = null, dim = 0.35f)
