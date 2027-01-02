package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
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

internal const val ART_PX = 80

@Immutable
internal class ArtworkLook(val palette: ThemeColors)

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

/* One request per track for the small artwork, read off the main thread. Its pixels give the palette. */
@Composable
internal fun rememberArtwork(artUrl: String?, shown: String? = null): ArtworkStatus {
    val context = LocalContext.current
    var latest by remember { mutableStateOf<ArtworkReading?>(null) }
    val retry = rememberImageRetry(artUrl)
    LaunchedEffect(artUrl, retry.askedOn) {
        val reading = artUrl?.let { ArtworkReading(it, lookFor(context, it, shown)) }
        latest = reading
        retry.failed = reading != null && reading.look == null
    }
    return artUrl?.let(::readLook)?.let { ArtworkStatus.Loaded(it) } ?: artworkStatus(artUrl, latest)
}

private const val LOOKS_KEPT = 16

/* The last few looks read, so artwork read ahead draws at once. */
private val looks = object : LinkedHashMap<String, ArtworkLook>(LOOKS_KEPT, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkLook>) = size > LOOKS_KEPT
}

/* Each url names its server, so a sign-out leaves none of them behind. */
fun forgetArtwork() = synchronized(looks) { looks.clear() }

private fun readLook(url: String): ArtworkLook? = synchronized(looks) { looks[url] }

private suspend fun lookFor(context: Context, url: String, shown: String? = null): ArtworkLook? =
    readLook(url) ?: (pictureAtHand(context, shown)?.let { lookOf(it.asAndroidBitmap()) } ?: loadLook(context, url))?.also { look -> synchronized(looks) { looks[url] = look } }

/* Reads the small artwork at `url` ahead: a CasaTheme given it next shows its colours in the same
   frame, so a change of artwork can be timed with what else changes on screen. Where a card has just `shown` a larger copy
   of it, that is read instead of waiting for the server. */
suspend fun preloadArtwork(context: Context, url: String, shown: String? = null) {
    lookFor(context, url, shown)
}

private suspend fun loadLook(context: Context, url: String): ArtworkLook? = orNoArtwork {
    val request = ImageRequest.Builder(context).data(url).size(ART_PX).allowHardware(false).build()
    lookOf((SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null)
}

private suspend fun lookOf(picture: Bitmap): ArtworkLook = withContext(Dispatchers.Default) {
    val readable = if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false)
    val small = if (readable.width <= ART_PX) readable else Bitmap.createScaledBitmap(readable, ART_PX, (ART_PX * readable.height / readable.width).coerceAtLeast(1), true)
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    ArtworkLook(artworkLookPalette(pixels))
}

/* Artwork is decoration: an image that cannot be read draws as no artwork instead of ending the app. */
internal inline fun <T : Any> orNoArtwork(read: () -> T?): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
