package com.skullpluggery.casaamp.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.skullpluggery.casaamp.core.theme.ThemeColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* The part of the artwork behind now playing's title block: the cover fills the left half of the screen,
   so the details column covers most of its width, and the block sits in its lower half. */
private val textBlockOfArtwork = TextRegion(left = 0f, top = 0.45f, right = 0.9f, bottom = 1f)

/* What one load of a track's small artwork gives the screens. */
@Immutable
internal class ArtworkLook(val backdrop: ImageBitmap, val textLuminance: Float, val palette: ThemeColors)

@Immutable
internal sealed interface ArtworkStatus {
    /* No artwork, or it failed to load. */
    data object None : ArtworkStatus

    data class Loading(val previous: ArtworkLook?) : ArtworkStatus

    data class Loaded(val look: ArtworkLook) : ArtworkStatus
}

/* The last finished load; `look` is null when it failed. */
internal class ArtworkReading(val url: String, val look: ArtworkLook?)

internal fun artworkStatus(url: String?, latest: ArtworkReading?): ArtworkStatus = when {
    url == null -> ArtworkStatus.None
    latest?.url == url -> latest.look?.let { ArtworkStatus.Loaded(it) } ?: ArtworkStatus.None
    else -> ArtworkStatus.Loading(previous = latest?.look)
}

internal val ArtworkStatus.backdrop: ImageBitmap?
    get() = when (this) {
        ArtworkStatus.None -> null
        is ArtworkStatus.Loading -> previous?.backdrop
        is ArtworkStatus.Loaded -> look.backdrop
    }

internal val LocalArtwork = compositionLocalOf<ArtworkStatus> { ArtworkStatus.None }

/* One request per track for the small artwork, read off the main thread. Its pixels give the softened
   backdrop, the palette a theme may take from the artwork, and the brightness behind the title block; the
   last two are read before softening: blurred, a detailed cover's bright bands and small vivid accents would
   average away. */
@Composable
internal fun rememberArtwork(artUrl: String?): ArtworkStatus {
    val context = LocalContext.current
    var latest by remember { mutableStateOf<ArtworkReading?>(null) }
    LaunchedEffect(artUrl) {
        latest = artUrl?.let { ArtworkReading(it, loadLook(context, it)) }
    }
    return artworkStatus(artUrl, latest)
}

private suspend fun loadLook(context: Context, url: String): ArtworkLook? = orNoArtwork {
    val request = ImageRequest.Builder(context).data(url).size(ART_PX).allowHardware(false).build()
    val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
    withContext(Dispatchers.Default) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        ArtworkLook(
            backdrop = softened(pixels, bitmap.width, bitmap.height).asImageBitmap(),
            textLuminance = brightestLuminance(pixels, bitmap.width, bitmap.height, textBlockOfArtwork),
            palette = artworkLookPalette(pixels),
        )
    }
}

/* Artwork is decoration: an image that cannot be read draws as no artwork instead of ending the app. */
internal inline fun <T : Any> orNoArtwork(read: () -> T?): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
