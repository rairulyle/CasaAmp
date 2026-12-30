package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.PLACEHOLDER_ICON
import com.skullpluggery.casaamp.theme.icon
import com.skullpluggery.casaamp.theme.rememberImageRetry
import kotlinx.coroutines.delay

private const val CROSSFADE_MILLIS = 200

/* `missing` stands in for a picture that is not there or cannot be loaded, and not for one that is still on its way.
   `smaller` is the same picture where it may have been seen already: it stands in until the larger one is there. */
@Composable
fun Artwork(url: String?, missing: Placeholder, modifier: Modifier, shape: Shape, smaller: String? = null) {
    val context = LocalContext.current
    var loaded by remember(url) { mutableStateOf(false) }
    var absent by remember(url) { mutableStateOf(url == null) }
    var settled by remember(url) { mutableStateOf(false) }
    val retry = rememberImageRetry(url)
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
        if (absent) {
            CasaIcon(
                icon = missing.icon,
                contentDescription = null,
                tint = CasaTheme.colors.textTertiary,
                modifier = Modifier.fillMaxSize(PLACEHOLDER_ICON),
            )
        }
        /* Keyed as well as remembered: Coil ignores a new request that equals the last one. */
        if (url != null) key(retry.askedOn) {
            AsyncImage(
                model = remember(url, smaller) { ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(smaller).crossfade(CROSSFADE_MILLIS).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = {
                    loaded = it is AsyncImagePainter.State.Success || (it is AsyncImagePainter.State.Loading && it.painter != null)
                    retry.failed = it is AsyncImagePainter.State.Error
                    /* Kept while a failed one is asked for again, or the icon would blink. */
                    absent = !loaded && (absent || retry.failed)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
