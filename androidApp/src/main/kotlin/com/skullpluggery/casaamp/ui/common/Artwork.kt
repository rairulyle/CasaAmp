package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import kotlinx.coroutines.delay

private const val CROSSFADE_MILLIS = 200

/** The number of the server connection in use; null without one. */
val LocalConnection = compositionLocalOf<Int?> { null }

/* An image that failed is asked for once more on each new connection: the server may just have been restarting. */
internal fun asksAgain(failed: Boolean, askedOn: Int?, connection: Int?): Boolean =
    failed && connection != null && connection != askedOn

@Composable
fun Artwork(url: String?, modifier: Modifier, shape: Shape) {
    val context = LocalContext.current
    var loaded by remember(url) { mutableStateOf(false) }
    var settled by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    val connection = LocalConnection.current
    var askedOn by remember(url) { mutableStateOf(connection) }
    LaunchedEffect(url, failed, connection) {
        if (asksAgain(failed, askedOn, connection)) askedOn = connection
    }
    LaunchedEffect(loaded) {
        if (loaded) {
            delay(CROSSFADE_MILLIS.toLong())
            settled = true
        }
    }
    /* The fill is the placeholder only, kept until the image has faded in over it: under a loaded image it would
       be one more blended draw for nothing. An image with transparent parts then shows what is behind the card. */
    val placeholder = if (settled) Modifier else Modifier.background(CasaTheme.colors.fill)
    Box(modifier = modifier.clip(shape).then(placeholder), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = CasaTheme.colors.textTertiary,
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
        /* Keyed as well as remembered: Coil ignores a new request that equals the last one. */
        if (url != null) key(askedOn) {
            AsyncImage(
                model = remember(url) { ImageRequest.Builder(context).data(url).crossfade(CROSSFADE_MILLIS).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = {
                    loaded = it is AsyncImagePainter.State.Success
                    failed = it is AsyncImagePainter.State.Error
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
