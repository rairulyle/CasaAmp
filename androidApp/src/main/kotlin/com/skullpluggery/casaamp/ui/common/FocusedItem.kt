package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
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

/* The screens that show the hero's name and picture. */
val heroScreens = setOf<NavKey>(Destination.Home, Destination.Library)

/* The screens that take only their colours from the focused item or the open page, so no large image is loaded for them. */
fun takesOnlyColours(top: NavKey?): Boolean = top == Destination.Search || top is Destination.Item

/* The artwork the screen's colours come from. Where the hero shows, they change with its name and picture. */
fun artworkInView(top: NavKey?, hero: Hero?, colours: String?, playing: String?): String? = when {
    top in heroScreens -> hero?.smallArt ?: playing
    takesOnlyColours(top) -> colours ?: playing
    else -> playing
}

/* Decides the hero of Home and Library, and the colours of Search, from the card or row under focus, and the
   colours of an item's page from the item. Nothing happens until focus has rested on a card for HERO_SETTLE, so moving along a shelf loads nothing. `target` is the hero to load; `shown` follows it
   once both its image and its palette are ready (or COLOURS_WAIT after the image), so its name, its colours and
   its picture change together, and the previous hero stays until then (and stays if the image never loads).
   With no card under focus the hero is the playing track, or nothing. `colours` is the small artwork of the
   latest target whose palette is ready. */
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

    private val _colours = MutableStateFlow<String?>(null)
    val colours: StateFlow<String?> = _colours.asStateFlow()

    private var focusedItem: MediaItem? = null
    private var page: MediaItem? = null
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

    /* An item's page is on top, and counts before any focus until it closes. Nothing is moving, so it does not wait
       to settle. Apart from the focus: the card it was opened from can be the same item, and loses focus after the
       page opens and gets it back before the page is gone. */
    fun opened(item: MediaItem) {
        page = item
        settle(after = Duration.ZERO)
    }

    fun closed(item: MediaItem) {
        if (page != item) return
        page = null
        settle()
    }

    fun playing(hero: Hero?) {
        playingHero = hero
        if (followsPlaying && settling?.isActive != true) show(hero)
    }

    /* The image at `url` has loaded; it counts only for the hero to show now. */
    fun ready(url: String) {
        if (_target.value?.largeArt != url) return
        imageLoaded = url
        advance()
    }

    /* The palette and backdrop of the small artwork at `url` are ready to draw. */
    fun coloursReady(url: String) {
        coloursLoaded = url
        advance()
    }

    private fun advance() {
        val hero = _target.value ?: return
        val coloured = coloursLoaded == hero.smallArt
        if (coloured) _colours.value = hero.smallArt
        if (imageLoaded != hero.largeArt) return
        waitingForColours?.cancel()
        if (coloured) {
            _shown.value = hero
            return
        }
        waitingForColours = scope.launch {
            delay(COLOURS_WAIT)
            _shown.value = hero
        }
    }

    /* After signing out nothing of the last session is shown or remembered. */
    fun forget() {
        settling?.cancel()
        waitingForColours?.cancel()
        focusedItem = null
        page = null
        playingHero = null
        followsPlaying = true
        coloursLoaded = null
        playlistArt.clear()
        show(null)
    }

    /* A card without artwork keeps the previous hero; a page without any takes the playing track's colours. */
    private fun settle(after: Duration = HERO_SETTLE) {
        settling?.cancel()
        settling = scope.launch {
            delay(after)
            val open = page
            val item = open ?: focusedItem
            val hero = item?.let { heroOf(it) }
            followsPlaying = item == null || (open != null && hero == null)
            if (followsPlaying) show(playingHero) else hero?.let(::show)
        }
    }

    private fun show(hero: Hero?) {
        if (hero == _target.value) return
        waitingForColours?.cancel()
        /* An image is reported once, and only the shown hero's is still held when the target moves on. Tracks of one
           album share theirs, so the next of them has nothing left to load. */
        if (hero?.largeArt != _target.value?.largeArt) imageLoaded = _shown.value?.largeArt
        _target.value = hero
        if (hero == null) {
            _shown.value = null
            _colours.value = null
            imageLoaded = null
        } else {
            advance()
        }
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

/* Cards and track rows report focus here on the screens that follow it; elsewhere nothing is provided and they report nothing. */
interface FocusReporter {
    fun focused(item: MediaItem)
    fun unfocused(item: MediaItem)
}

val LocalFocusReporter = staticCompositionLocalOf<FocusReporter?> { null }

@Composable
fun Modifier.reportsFocus(item: MediaItem): Modifier {
    val reporter = LocalFocusReporter.current ?: return this
    return onFocusChanged { if (it.hasFocus) reporter.focused(item) else reporter.unfocused(item) }
}
