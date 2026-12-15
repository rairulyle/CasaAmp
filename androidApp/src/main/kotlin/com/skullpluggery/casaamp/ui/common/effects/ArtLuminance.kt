package com.skullpluggery.casaamp.ui.common.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

/* A part of the artwork, in fractions of its width and height. */
data class TextRegion(val left: Float, val top: Float, val right: Float, val bottom: Float)

/* How bright the artwork gets inside `region`, as relative luminance, worked out off the main thread once
   per track. It reads the same 80 px image the background softens (Coil's disk cache has it, so nothing
   new is fetched), before softening: blurred, a detailed cover's bright bands would average away. Null
   until known. */
@Composable
fun rememberArtLuminance(artUrl: String?, region: TextRegion): State<Float?> {
    val context = LocalContext.current
    return produceState<Float?>(initialValue = null, artUrl, region) {
        value = artUrl?.let { url ->
            val request = ImageRequest.Builder(context).data(url).size(ART_PX).allowHardware(false).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.let { bitmap ->
                withContext(Dispatchers.Default) {
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    brightestLuminance(pixels, bitmap.width, bitmap.height, region)
                }
            }
        }
    }
}

/* The brightest pixel decides: at 80 px a thin bright band is already only a few pixels wide, and any
   share of the text may sit over it. */
internal fun brightestLuminance(pixels: IntArray, width: Int, height: Int, region: TextRegion): Float {
    val left = (region.left * width).toInt().coerceIn(0, width - 1)
    val right = (region.right * width).toInt().coerceIn(left + 1, width)
    val top = (region.top * height).toInt().coerceIn(0, height - 1)
    val bottom = (region.bottom * height).toInt().coerceIn(top + 1, height)
    return (top until bottom).maxOf { y -> (left until right).maxOf { x -> luminance(pixels[y * width + x]) } }
}

private fun luminance(argb: Int): Float =
    0.2126f * linear(argb shr 16 and 0xFF) + 0.7152f * linear(argb shr 8 and 0xFF) + 0.0722f * linear(argb and 0xFF)

private fun linear(channel: Int): Float {
    val v = channel / 255f
    return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
}
