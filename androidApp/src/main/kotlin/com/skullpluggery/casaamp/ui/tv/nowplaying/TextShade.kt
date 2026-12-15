package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import com.skullpluggery.casaamp.ui.common.effects.ArtworkStatus
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import kotlin.math.pow

private const val MIN_CONTRAST = 4.5
private const val SUBTITLE_ALPHA = 0.7
private const val SEARCH_STEPS = 20

/* Where the title block sits, in fractions of the screen: the details column and the lower half. The shade
   is full over it and fades out within SHADE_FALLOFF around it. */
private const val TEXT_RIGHT = 0.46f
private const val TEXT_TOP = 0.54f
private const val SHADE_FALLOFF = 0.12f

/* No artwork needs no shade; artwork not read yet is shaded as if it were white. */
internal fun textShadeOf(artwork: ArtworkStatus): Float = when (artwork) {
    ArtworkStatus.None -> 0f
    is ArtworkStatus.Loading -> textShadeFor(1f)
    is ArtworkStatus.Loaded -> textShadeFor(artwork.look.textLuminance)
}

/* The least black shade that gives the subtitle (white at 70%, the dimmer of the two) at least 4.5:1
   against artwork whose brightest part has this relative luminance. */
internal fun textShadeFor(artLuminance: Float): Float {
    val behind = encoded(artLuminance.toDouble())
    val enough = { shade: Double ->
        val shaded = behind * (1 - shade)
        val text = SUBTITLE_ALPHA + (1 - SUBTITLE_ALPHA) * shaded
        (linear(text) + 0.05) / (linear(shaded) + 0.05) >= MIN_CONTRAST
    }
    if (enough(0.0)) return 0f
    val (_, high) = (1..SEARCH_STEPS).fold(0.0 to 1.0) { (low, high), _ ->
        val middle = (low + high) / 2
        if (enough(middle)) low to middle else middle to high
    }
    return high.toFloat()
}

private fun linear(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

private fun encoded(luminance: Double) =
    if (luminance <= 0.0031308) luminance * 12.92 else 1.055 * luminance.pow(1 / 2.4) - 0.055

/* Black behind the title block at `strength`, falling off softly to the right and above, so the cover
   still melts into the background everywhere else. One fill: the two falloffs multiplied by the shader. */
internal fun Modifier.textShade(strength: () -> Float) = drawWithCache {
    val top = size.height * (TEXT_TOP - SHADE_FALLOFF)
    val right = size.width * (TEXT_RIGHT + SHADE_FALLOFF)
    val down = LinearGradientShader(
        from = Offset(0f, top),
        to = Offset(0f, size.height * TEXT_TOP),
        colors = listOf(Color.Transparent, CasaColors.textShade),
    )
    val across = LinearGradientShader(
        from = Offset(size.width * TEXT_RIGHT, 0f),
        to = Offset(right, 0f),
        colors = listOf(CasaColors.textShade, Color.Transparent),
    )
    val shade = ShaderBrush(ComposeShader(down, across, PorterDuff.Mode.DST_IN))
    onDrawBehind { drawRect(shade, topLeft = Offset(0f, top), size = Size(right, size.height - top), alpha = strength()) }
}
