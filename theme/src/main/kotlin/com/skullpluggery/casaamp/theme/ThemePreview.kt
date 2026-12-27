package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val PREVIEW_FROM = 0x3730A3
private const val PREVIEW_TO = 0xF97316
private const val DETAILED_ART_PX = 256
private const val RING_PX = 6f
private const val SPOKES = 48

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

/* Fine rings cut by spokes, for judging how a drawing copes with a detailed cover. */
private fun previewDetailedArt(): ImageBitmap {
    val side = DETAILED_ART_PX
    val pixels = IntArray(side * side) { i ->
        val x = i % side - side / 2f
        val y = i / side - side / 2f
        val ring = (hypot(x, y) / RING_PX).toInt() % 2 == 0
        val spoke = ((atan2(y, x) + PI) / (2 * PI) * SPOKES).toInt() % 2 == 0
        when {
            ring && spoke -> 0xFFF2C14E.toInt()
            ring -> 0xFF1D3557.toInt()
            spoke -> 0xFFE63946.toInt()
            else -> 0xFFF1FAEE.toInt()
        }
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/* The covers a preview can show: a gradient, fine detail, the extremes, or none (a null `artUrl`). */
enum class PreviewCover(internal val art: () -> ImageBitmap?) {
    GRADIENT({ previewArt(PREVIEW_FROM, PREVIEW_TO) }),
    DETAILED(::previewDetailedArt),
    WHITE({ previewArt(0xFFFFFF, 0xFFFFFF) }),
    BLACK({ previewArt(0x000000, 0x000000) }),
    NONE({ null }),
    ;

    val previewUrl: String? get() = if (this == NONE) null else "preview"
}

class PreviewCovers : PreviewParameterProvider<PreviewCover> {
    override val values = PreviewCover.entries.asSequence()
}

private fun previewLook(art: ImageBitmap): ArtworkLook {
    val pixels = IntArray(art.width * art.height).also { art.readPixels(it) }
    return ArtworkLook(backdrop = art, textLuminance = 0.5f, centredTextLuminance = 0.5f, lyricsLuminance = 0.5f, palette = artworkLookPalette(pixels))
}

/* For previews: the theme with `cover` as every artwork and the source of its colours, since a preview loads no image. */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun CasaThemePreview(spec: ThemeSpec, cover: PreviewCover = PreviewCover.GRADIENT, content: @Composable () -> Unit) {
    val art = remember(cover) { cover.art() }
    val status = remember(art) { art?.let { ArtworkStatus.Loaded(previewLook(it)) } ?: ArtworkStatus.None }
    CasaTheme(spec = spec, artUrl = null, reduceEffects = false) {
        CompositionLocalProvider(
            LocalArtwork provides status,
            LocalCasaColors provides remember(spec, status) { themeColors(spec, artworkColors(spec.palette, status)) },
            LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { (art ?: previewArt(PREVIEW_FROM, PREVIEW_TO)).asAndroidBitmap().asImage() },
            content = content,
        )
    }
}
