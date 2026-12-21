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

/* The part of the artwork behind now playing's title block, in the cover's lower half: with the lyrics
   beside it, the cover fills the left half of the screen and the details column covers most of its width;
   without, the cover stands in the middle and the centred column covers all but its edges. */
private val textBlockOfArtwork = TextRegion(left = 0f, top = 0.45f, right = 0.9f, bottom = 1f)
private val centredTextBlockOfArtwork = TextRegion(left = 0.05f, top = 0.45f, right = 0.95f, bottom = 1f)

/* The part of the softened backdrop behind the lyrics: the right half of the screen, with some margin. */
private val lyricsSideOfBackdrop = TextRegion(left = 0.4f, top = 0f, right = 1f, bottom = 1f)

@Immutable
internal class ArtworkLook(
    val backdrop: ImageBitmap,
    val textLuminance: Float,
    val centredTextLuminance: Float,
    val lyricsLuminance: Float,
    val palette: ThemeColors,
)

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
   backdrop, the palette a theme may take from the artwork, the brightness behind the title block and the
   brightness of the backdrop behind the lyrics. The palette and the title's brightness are read before
   softening: blurred, a detailed cover's bright bands and small vivid accents would average away. The
   lyrics sit over the softened image itself. */
@Composable
internal fun rememberArtwork(artUrl: String?): ArtworkStatus {
    val context = LocalContext.current
    var latest by remember { mutableStateOf<ArtworkReading?>(null) }
    LaunchedEffect(artUrl) {
        latest = artUrl?.let { ArtworkReading(it, lookFor(context, it)) }
    }
    return artUrl?.let(::readLook)?.let { ArtworkStatus.Loaded(it) } ?: artworkStatus(artUrl, latest)
}

private const val LOOKS_KEPT = 4

/* The last few looks read, so artwork read ahead draws at once. */
private val looks = object : LinkedHashMap<String, ArtworkLook>(LOOKS_KEPT, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkLook>) = size > LOOKS_KEPT
}

/* Each url names its server, so a sign-out leaves none of them behind. */
fun forgetArtwork() = synchronized(looks) { looks.clear() }

private fun readLook(url: String): ArtworkLook? = synchronized(looks) { looks[url] }

private suspend fun lookFor(context: Context, url: String): ArtworkLook? =
    readLook(url) ?: loadLook(context, url)?.also { look -> synchronized(looks) { looks[url] = look } }

/* Reads the small artwork at `url` ahead: a CasaTheme given it next shows its colours and backdrop in the
   same frame, so a change of artwork can be timed with what else changes on screen. */
suspend fun preloadArtwork(context: Context, url: String) {
    lookFor(context, url)
}

private suspend fun loadLook(context: Context, url: String): ArtworkLook? = orNoArtwork {
    val request = ImageRequest.Builder(context).data(url).size(ART_PX).allowHardware(false).build()
    val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
    withContext(Dispatchers.Default) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val soft = softened(pixels, bitmap.width, bitmap.height)
        val softPixels = IntArray(soft.width * soft.height)
        soft.getPixels(softPixels, 0, soft.width, 0, 0, soft.width, soft.height)
        ArtworkLook(
            backdrop = soft.asImageBitmap(),
            textLuminance = brightestLuminance(pixels, bitmap.width, bitmap.height, textBlockOfArtwork),
            centredTextLuminance = brightestLuminance(pixels, bitmap.width, bitmap.height, centredTextBlockOfArtwork),
            lyricsLuminance = brightestLuminance(softPixels, soft.width, soft.height, lyricsSideOfBackdrop),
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
