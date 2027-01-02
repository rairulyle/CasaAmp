package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

val HERO_SETTLE: Duration = 350.milliseconds

/* How long a loaded hero image waits for its palette before it shows without it. */
val COLOURS_WAIT: Duration = 600.milliseconds

/* `kind` leads the line as a word; `parts` follow it, each only when the item carries it. */
data class HeroDetails(@get:StringRes val kind: Int?, val parts: List<String>)

data class Hero(
    val name: String,
    val details: HeroDetails,
    val largeArt: String?,
    val smallArt: String?,
    val cardArt: String? = null,
)

/* The picture is drawn from the large image and the colours come from the small one, or from a card's if that is at hand, so a hero has both or neither. */
private fun Hero.withoutArt() = copy(largeArt = null, smallArt = null)

internal fun heroDetails(item: MediaItem): HeroDetails {
    val artists = item.artistNames.takeIf { it.isNotEmpty() }
    val parts = when (item.mediaType) {
        MediaType.ALBUM -> listOfNotNull(artists, item.year?.toString())
        MediaType.TRACK -> listOfNotNull(artists, item.album?.name?.takeIf { it.isNotEmpty() })
        MediaType.PLAYLIST -> listOfNotNull(item.owner.takeIf { it.isNotEmpty() })
        MediaType.AUDIOBOOK, MediaType.PODCAST, MediaType.PODCAST_EPISODE -> listOfNotNull(item.byline.takeIf { it.isNotEmpty() })
        MediaType.ARTIST, MediaType.RADIO, MediaType.GENRE, MediaType.FOLDER, MediaType.UNKNOWN -> emptyList()
    }
    return HeroDetails(itemKindOf(item), parts)
}

/* A playlist without artwork shows the album artwork of its first track that has any, else that track's own. */
fun playlistArtOf(tracks: List<MediaItem>): MediaImage? = tracks.firstNotNullOfOrNull { it.album?.art ?: it.art }

fun NowPlaying.hero(): Hero? {
    if (!hasTrack) return null
    return Hero(
        name = title,
        details = HeroDetails(null, listOfNotNull(subtitle.takeIf { it.isNotEmpty() })),
        largeArt = artUrl(ArtSize.S1024),
        smallArt = artUrl(ArtSize.S80),
        cardArt = artUrl(ArtSize.S256),
    )
}

/* Where a hero's large image is drawn. */
fun showsHero(top: NavKey?): Boolean = top == Destination.Home

private val followsItsItems = setOf<NavKey>(Destination.Home, Destination.Library, Destination.Search)

private fun followsTheItemInView(top: NavKey?) = top in followsItsItems || top is Destination.Item

/* The artwork the screen's colours come from. */
fun artworkInView(top: NavKey?, colours: String?, playing: String?): String? =
    if (followsTheItemInView(top)) colours ?: playing else playing

/* Decides the colours of Library and Search from the card or row under focus, those of Home from the page its hero is on,
   and those of an item's page from the item. Nothing happens until focus has rested on a card for HERO_SETTLE, so moving
   along a shelf loads nothing. `target` is the hero to load; `shown` follows it once both its image and its palette are
   ready (or COLOURS_WAIT after the image), so its name, its colours and its picture change together, and the previous
   hero stays until then. An item without a picture, or whose picture fails, shows its name at once, in the playing
   track's colours. With no card under focus the hero is the playing track, or nothing. While no hero screen is on
   top no large image is loaded: `colours` follows the palette alone, and `shown` is kept only as long as it is still
   the target, so coming back never shows an old hero. */
class FocusedItem(
    private val scope: CoroutineScope,
    private val artUrl: (MediaImage, ArtSize) -> String?,
    private val firstTrackArt: suspend (playlist: MediaItem) -> MediaImage?,
) : FocusReporter {
    private val _target = MutableStateFlow<Hero?>(null)
    val target: StateFlow<Hero?> = _target.asStateFlow()
    private val _shown = MutableStateFlow<Hero?>(null)
    val shown: StateFlow<Hero?> = _shown.asStateFlow()
    private val _colours = MutableStateFlow<String?>(null)
    val colours: StateFlow<String?> = _colours.asStateFlow()
    private val _heroOnTop = MutableStateFlow(true)
    val heroOnTop: StateFlow<Boolean> = _heroOnTop.asStateFlow()

    private var focusedItem: MediaItem? = null
    private var focusOwner: Any? = null
    private var page: Page? = null
    private val before = mutableMapOf<String, Before>()
    private var playingHero: Hero? = null
    private var settling: Job? = null
    private var followsPlaying = true
    private var imageLoaded: String? = null
    private var coloursLoaded: String? = null
    private var waitingForColours: Job? = null

    /* Per playlist uri, for the session: its first track's artwork, null when it has none. A failed read is not
       kept, so the playlist is asked again, after a reconnect for instance. */
    private val playlistArt = mutableMapOf<String, MediaImage?>()

    override fun focused(item: MediaItem, owner: Any) {
        focusedItem = item
        focusOwner = owner
        if (page == null) settle()
    }

    override fun unfocused(owner: Any) {
        if (focusOwner !== owner) return
        focusedItem = null
        focusOwner = null
        if (page == null) settle()
    }

    /* `settled` where no focus will come and choose another hero: Home, and a screen used by touch. */
    fun setHeroOnTop(onTop: Boolean, settled: Boolean = false) {
        if (_heroOnTop.value == onTop) return
        _heroOnTop.value = onTop
        if (!onTop) {
            dropOldHero()
            advance()
            return
        }
        /* What another screen targeted is not this one's hero: the focus decides it, and the colours stay until then. */
        val current = _shown.value
        if (current == null) _target.value = null else _colours.value = current.smallArt
        settle(after = if (settled) Duration.ZERO else HERO_SETTLE)
    }

    /* An item's page is on top, showing `art`, and counts before any focus until it closes. Nothing is moving, so it does not wait
       to settle. The full item replaces the one the page opened with, and is not looked up again for the same artwork. */
    fun opened(uri: String, item: MediaItem, art: MediaImage? = item.art) {
        val same = page?.uri == uri && page?.art == art
        if (before[uri]?.left != false) before[uri] = Before(_target.value, followsPlaying)
        page = Page(uri, item, art)
        if (!same) settle(after = Duration.ZERO)
    }

    /* Once it has `left`, and is not only covered by another page, the colors of what it was opened from are back at once, and
       not after the time that focus takes to settle there. */
    fun closed(uri: String, left: Boolean = false) {
        if (page?.uri != uri) return
        page = null
        if (left) {
            before[uri]?.left = true
            show(heroBefore(uri))
        }
        settle()
    }

    /* The small artwork of what was the hero when the page with this `uri` was opened. */
    fun artBefore(uri: String): String? = heroBefore(uri)?.smallArt

    private fun heroBefore(uri: String): Hero? = before[uri]?.run { if (wasPlaying) playingHero else hero }

    /* The top bar opened a screen and keeps focus, so there is no card to wait for: not the open page's item either. */
    fun openedFromBar() {
        settling?.cancel()
        focusedItem = null
        focusOwner = null
        page = null
        followsPlaying = true
        show(playingHero)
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

    /* The image at `url` could not be loaded. */
    fun failed(url: String) {
        _target.value?.takeIf { it.largeArt == url }?.let { show(it.withoutArt()) }
    }

    /* The palette and backdrop of the small artwork at `url` are ready to draw. */
    fun coloursReady(url: String) {
        coloursLoaded = url
        advance()
    }

    private fun advance() {
        val hero = _target.value?.takeIf { it.largeArt != null } ?: return
        val coloured = coloursLoaded == hero.smallArt
        if (coloured && !_heroOnTop.value) _colours.value = hero.smallArt
        if (imageLoaded != hero.largeArt) return
        waitingForColours?.cancel()
        if (coloured) return reveal(hero)
        waitingForColours = scope.launch {
            delay(COLOURS_WAIT)
            _target.value?.let(::reveal)
        }
    }

    private fun reveal(hero: Hero) {
        _shown.value = hero
        _colours.value = hero.smallArt
    }

    private fun dropOldHero() {
        if (_shown.value?.largeArt == _target.value?.largeArt) return
        waitingForColours?.cancel()
        _shown.value = null
        imageLoaded = null
    }

    /* After signing out nothing of the last session is shown or remembered. */
    fun forget() {
        settling?.cancel()
        waitingForColours?.cancel()
        focusedItem = null
        focusOwner = null
        page = null
        playingHero = null
        followsPlaying = true
        coloursLoaded = null
        before.clear()
        playlistArt.clear()
        show(null)
    }

    private fun settle(after: Duration = HERO_SETTLE) {
        settling?.cancel()
        settling = scope.launch {
            delay(after)
            val opened = page
            val item = opened?.item ?: focusedItem
            val hero = item?.let { heroOf(it, if (opened == null) it.art else opened.art) }
            followsPlaying = item == null
            show(hero ?: playingHero)
        }
    }

    private fun show(hero: Hero?) {
        if (hero == _target.value) return advance()
        waitingForColours?.cancel()
        /* An image is reported once, and only the shown hero's is still held when the target moves on. Tracks of one
           album share theirs, so the next of them has nothing left to load. */
        if (hero?.largeArt != _target.value?.largeArt) imageLoaded = _shown.value?.largeArt
        _target.value = hero
        if (hero?.largeArt == null) {
            _shown.value = hero.takeIf { _heroOnTop.value || it == _shown.value }
            _colours.value = null
            imageLoaded = null
        } else {
            if (!_heroOnTop.value) dropOldHero()
            advance()
        }
    }

    private suspend fun heroOf(item: MediaItem, own: MediaImage?): Hero {
        val art = own ?: if (item.mediaType == MediaType.PLAYLIST) playlistFallback(item) else null
        return Hero(
            name = item.name,
            details = heroDetails(item),
            largeArt = art?.let { artUrl(it, ArtSize.S1024) },
            smallArt = art?.let { artUrl(it, ArtSize.S80) },
            cardArt = art?.let { artUrl(it, ArtSize.S256) },
        )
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

/* `uri` is the one the page was opened with: the item read for it can come back under its library uri. */
private class Page(val uri: String, val item: MediaItem, val art: MediaImage?)

private class Before(val hero: Hero?, val wasPlaying: Boolean, var left: Boolean = false)

/* Cards and track rows report focus here on the screens that follow it; elsewhere nothing is provided and they report nothing. */
interface FocusReporter {
    /* `owner` is the card or row itself: one item can stand in two shelves, and its data can change while it has focus. */
    fun focused(item: MediaItem, owner: Any)
    fun unfocused(owner: Any)
}

val LocalFocusReporter = staticCompositionLocalOf<FocusReporter?> { null }

@Composable
fun Modifier.reportsFocus(item: MediaItem): Modifier {
    val reporter = LocalFocusReporter.current ?: return this
    val owner = remember { Any() }
    return onFocusChanged { if (it.hasFocus) reporter.focused(item, owner) else reporter.unfocused(owner) }
}
