package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.Icon
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.skullpluggery.casaamp.theme.CasaTheme

@Composable
fun Artwork(url: String?, modifier: Modifier, shape: Shape) {
    val context = LocalContext.current
    var loaded by remember(url) { mutableStateOf(false) }
    // The fill is the placeholder only: under a loaded image it would be one more blended draw for nothing.
    val placeholder = if (loaded) Modifier else Modifier.background(CasaTheme.colors.fill)
    Box(modifier = modifier.clip(shape).then(placeholder), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = CasaTheme.colors.textTertiary,
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
        if (url != null) {
            AsyncImage(
                model = remember(url) { ImageRequest.Builder(context).data(url).crossfade(true).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
