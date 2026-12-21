package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

val HERO_SETTLE: Duration = 350.milliseconds

/* How long a loaded hero image waits for its palette before it shows without it. */
val COLOURS_WAIT: Duration = 600.milliseconds

/* `kind` leads the line as a word; `parts` follow it, each only when the item carries it. */
data class HeroDetails(val kind: MediaType?, val parts: List<String>)

data class Hero(
    val name: String,
    val details: HeroDetails,
    val largeArt: String,
    val smallArt: String,
    val quality: QualityLine? = null,
)

internal fun heroDetails(item: MediaItem): HeroDetails {
    val artists = item.artistNames.takeIf { it.isNotEmpty() }
    return when (item.mediaType) {
        MediaType.ALBUM -> HeroDetails(MediaType.ALBUM, listOfNotNull(artists, item.year?.toString()))
        MediaType.TRACK -> HeroDetails(MediaType.TRACK, listOfNotNull(artists, item.album?.name?.takeIf { it.isNotEmpty() }))
        MediaType.PLAYLIST -> HeroDetails(MediaType.PLAYLIST, listOfNotNull(item.owner.takeIf { it.isNotEmpty() }))
        MediaType.ARTIST, MediaType.RADIO -> HeroDetails(item.mediaType, emptyList())
        MediaType.FOLDER, MediaType.UNKNOWN -> HeroDetails(null, emptyList())
    }
}

/* A playlist without artwork shows the album artwork of its first track that has any, else that track's own. */
fun playlistArtOf(tracks: List<MediaItem>): MediaImage? = tracks.firstNotNullOfOrNull { it.album?.art ?: it.art }

fun NowPlaying.hero(): Hero? {
    if (title.isEmpty()) return null
    val large = artUrl(ArtSize.S1024) ?: return null
    val small = artUrl(ArtSize.S80) ?: return null
    return Hero(name = title, details = HeroDetails(null, listOfNotNull(subtitle.takeIf { it.isNotEmpty() })), largeArt = large, smallArt = small)
}

/* The artwork the screen's colours come from: the hero's on Home and Library, the playing track's elsewhere. */
fun artworkInView(top: NavKey?, hero: Hero?, playing: String?): String? =
    if (top == Destination.Home || top == Destination.Library) hero?.smallArt ?: playing else playing

/* Decides the hero of Home and Library from the card under focus. Nothing happens until focus has rested on a
   card for HERO_SETTLE, so moving along a shelf loads nothing. `target` is the hero to load; `shown` follows it
   once both its image and its palette are ready (or COLOURS_WAIT after the image), so its name, its colours and
   its picture change together, and the previous hero stays until then (and stays if the image never loads).
   With no card under focus the hero is the playing track, or nothing. */
class FocusedItem(
    private val scope: CoroutineScope,
    private val artUrl: (MediaImage, ArtSize) -> String?,
    private val firstTrackArt: suspend (playlist: MediaItem) -> MediaImage?,
    private val quality: (MediaItem) -> QualityLine? = { null },
) : FocusReporter {
    private val _target = MutableStateFlow<Hero?>(null)
    val target: StateFlow<Hero?> = _target.asStateFlow()
    private val _shown = MutableStateFlow<Hero?>(null)
    val shown: StateFlow<Hero?> = _shown.asStateFlow()

    private var focusedItem: MediaItem? = null
    private var playingHero: Hero? = null
    private var settling: Job? = null
    private var followsPlaying = true
    private var imageLoaded: String? = null
    private var coloursLoaded: String? = null
    private var waitingForColours: Job? = null

    /* Per playlist uri, for the session: its first track's artwork, null when it has none. A failed read is not
       kept, so the playlist is asked again, after a reconnect for instance. */
    private val playlistArt = mutableMapOf<String, MediaImage?>()

    override fun focused(item: MediaItem) {
        focusedItem = item
        settle()
    }

    override fun unfocused(item: MediaItem) {
        if (focusedItem != item) return
        focusedItem = null
        settle()
    }

    fun playing(hero: Hero?) {
        playingHero = hero
        if (followsPlaying && settling?.isActive != true) show(hero)
    }

    /* The image at `url` has loaded; it counts only for the hero to show now. */
    fun ready(url: String) {
        val hero = _target.value?.takeIf { it.largeArt == url } ?: return
        imageLoaded = url
        if (coloursLoaded == hero.smallArt) return reveal(hero)
        waitingForColours?.cancel()
        waitingForColours = scope.launch {
            delay(COLOURS_WAIT)
            if (_target.value == hero) reveal(hero)
        }
    }

    /* The palette and backdrop of the small artwork at `url` are ready to draw. */
    fun coloursReady(url: String) {
        coloursLoaded = url
        val hero = _target.value ?: return
        if (hero.smallArt == url && imageLoaded == hero.largeArt) reveal(hero)
    }

    private fun reveal(hero: Hero) {
        waitingForColours?.cancel()
        _shown.value = hero
    }

    /* After signing out nothing of the last session is shown or remembered. */
    fun forget() {
        settling?.cancel()
        waitingForColours?.cancel()
        focusedItem = null
        playingHero = null
        followsPlaying = true
        imageLoaded = null
        coloursLoaded = null
        playlistArt.clear()
        show(null)
    }

    private fun settle() {
        settling?.cancel()
        settling = scope.launch {
            delay(HERO_SETTLE)
            val item = focusedItem
            followsPlaying = item == null
            if (item == null) show(playingHero) else heroOf(item)?.let(::show)
        }
    }

    private fun show(hero: Hero?) {
        if (hero != _target.value) waitingForColours?.cancel()
        _target.value = hero
        if (hero == null) _shown.value = null
    }

    private suspend fun heroOf(item: MediaItem): Hero? {
        val art = item.art ?: if (item.mediaType == MediaType.PLAYLIST) playlistFallback(item) else null
        art ?: return null
        val large = artUrl(art, ArtSize.S1024) ?: return null
        val small = artUrl(art, ArtSize.S80) ?: return null
        return Hero(name = item.name, details = heroDetails(item), largeArt = large, smallArt = small, quality = quality(item))
    }

    private suspend fun playlistFallback(playlist: MediaItem): MediaImage? {
        if (playlist.uri in playlistArt) return playlistArt[playlist.uri]
        val art = try {
            firstTrackArt(playlist)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        playlistArt[playlist.uri] = art
        return art
    }
}

/* Cards report focus here on the screens that have a hero; elsewhere nothing is provided and they report nothing. */
interface FocusReporter {
    fun focused(item: MediaItem)
    fun unfocused(item: MediaItem)
}

val LocalFocusReporter = staticCompositionLocalOf<FocusReporter?> { null }
