package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.roundToInt

private const val PREVIEW_FROM = 0x3730A3
private const val PREVIEW_TO = 0xF97316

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

/* For previews: the theme with a gradient as every artwork, since a preview loads no image. */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun CasaThemePreview(spec: ThemeSpec = Themes.default, content: @Composable () -> Unit) {
    val art = remember { previewArt(PREVIEW_FROM, PREVIEW_TO) }
    CasaTheme(spec = spec, artUrl = null, reduceEffects = false) {
        CompositionLocalProvider(
            LocalArtwork provides ArtworkStatus.Loaded(ArtworkLook(backdrop = art, textLuminance = 0.5f, centredTextLuminance = 0.5f, lyricsLuminance = 0.5f, palette = artworkPalette(PREVIEW_TO or (0xFF shl 24)))),
            LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { art.asAndroidBitmap().asImage() },
            content = content,
        )
    }
}
