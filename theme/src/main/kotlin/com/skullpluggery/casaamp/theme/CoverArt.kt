package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade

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
   the background. Drawn into its own layer once, so the fade costs nothing per frame. */
@Composable
internal fun CoverArt(artUrl: String?, modifier: Modifier = Modifier, centred: Boolean = false) {
    val colors = CasaTheme.colors
    Box(
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                val across = if (centred) {
                    Brush.horizontalGradient(*easedFade(SOLID_FROM_LEFT_CENTRED, GONE_TO_LEFT).reversedArray(), *easedFade(SOLID_TO_RIGHT_CENTRED, GONE_TO_RIGHT))
                } else {
                    Brush.horizontalGradient(*easedFade(SOLID_TO_RIGHT, GONE_TO_RIGHT))
                }
                val toBottom = Brush.verticalGradient(*easedFade(SOLID_TO_BOTTOM, GONE_TO_BOTTOM))
                onDrawWithContent {
                    drawContent()
                    drawRect(across, blendMode = BlendMode.DstIn)
                    drawRect(toBottom, blendMode = BlendMode.DstIn)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (artUrl == null) {
            Box(modifier = Modifier.fillMaxSize().background(colors.fill))
            Image(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.textTertiary),
                modifier = Modifier.fillMaxSize(PLACEHOLDER_ICON_FRACTION),
            )
        } else {
            HeldArtwork(url = artUrl, modifier = Modifier.fillMaxSize())
        }
    }
}

/* Keeps showing the previous track's image until the new one has loaded, then crossfades, so a track
   change never leaves the artwork empty. A track with no artwork takes this out of composition, which
   forgets the previous image. */
@Composable
internal fun HeldArtwork(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<MemoryCache.Key?>(null) }
    AsyncImage(
        model = remember(url) { ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(shown).crossfade(true).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { shown = it.result.memoryCacheKey },
        modifier = modifier,
    )
}

/* A linear fade ends in a visible line where it meets the background; an eased one does not. */
private fun easedFade(solid: Float, gone: Float): Array<Pair<Float, Color>> = Array(FADE_STOPS + 1) { i ->
    val t = i.toFloat() / FADE_STOPS
    solid + (gone - solid) * t to Color.Black.copy(alpha = 1 - t * t * (3 - 2 * t))
}

@Composable
private fun CoverArtPreview(artUrl: String?) = CasaThemePreview {
    Box(modifier = Modifier.fillMaxSize()) {
        ArtBackdrop(rememberArtLayers(previewArt(0xF97316, 0x1E1B4B)), dim = NOW_PLAYING_DIM)
        CoverArt(artUrl = artUrl, modifier = Modifier.fillMaxHeight().fillMaxWidth(0.52f))
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun CoverArtWithArtPreview() = CoverArtPreview("preview")

@Preview(device = "id:tv_1080p")
@Composable
private fun CoverArtNoArtPreview() = CoverArtPreview(null)
