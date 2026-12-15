package com.skullpluggery.casaamp.ui.common.effects

import kotlin.math.pow

/* A part of the artwork, in fractions of its width and height. */
internal data class TextRegion(val left: Float, val top: Float, val right: Float, val bottom: Float)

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
