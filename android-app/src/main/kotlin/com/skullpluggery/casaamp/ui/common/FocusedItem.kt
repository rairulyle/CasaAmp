package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.hasFormat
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

val HERO_SETTLE: Duration = 350.milliseconds

/* How long a loaded hero image waits for its palette before it shows without it. */
val COLOURS_WAIT: Duration = 600.milliseconds

/* `kind` leads the line as a word; `parts` follow it, each only when the item carries it. */
data class HeroDetails(@get:StringRes val kind: Int?, val parts: List<String>)

/* `uri` is the item it stands for, null for the playing track: a quality found late joins only its own item's hero. */
data class Hero(
    val name: String,
    val details: HeroDetails,
    val largeArt: String?,
    val smallArt: String?,
    val quality: QualityLine? = null,
    val uri: String? = null,
)

/* The picture is drawn from the large image and the colours come from the small one, so a hero has both or neither. */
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
    )
}

private val heroScreens = setOf<NavKey>(Destination.Home, Destination.Library)

/* Where the focused item's artwork and name stand at the top. Home has a hero of its own on a device used by touch. */
fun showsFocusedHero(top: NavKey?, layout: WindowLayout): Boolean =
    if (layout.television) top in heroScreens else top == Destination.Library && layout.heroBottom != null

/* Where a hero's large image is drawn, whichever hero it is. */
fun showsHero(top: NavKey?, layout: WindowLayout): Boolean = showsFocusedHero(top, layout) || top == Destination.Home

private fun followsTheItemInView(top: NavKey?) = top in heroScreens || top == Destination.Search || top is Destination.Item

/* The artwork the screen's colours come from. */
fun artworkInView(top: NavKey?, colours: String?, playing: String?): String? =
    if (followsTheItemInView(top)) colours ?: playing else playing

/* Decides the hero of Home and Library, and the colours of Search, from the card or row under focus, and the colours
   of an item's page from the item. Nothing happens until focus has rested on a card for HERO_SETTLE, so moving along
   a shelf loads nothing. `target` is the hero to load; `shown` follows it once both its image and its palette are
   ready (or COLOURS_WAIT after the image), so its name, its colours and its picture change together, and the previous
   hero stays until then. An item without a picture, or whose picture fails, shows its name at once, in the playing
   track's colours. With no card under focus the hero is the playing track, or nothing. While no hero screen is on
   top no large image is loaded: `colours` follows the palette alone, and `shown` is kept only as long as it is still
   the target, so coming back never shows an old hero. What else is found out
   about its quality joins its hero late, which waits for nothing and moves nothing. */
class FocusedItem(
    private val scope: CoroutineScope,
    private val artUrl: (MediaImage, ArtSize) -> String?,
    private val firstTrackArt: suspend (playlist: MediaItem) -> MediaImage?,
    private val quality: (MediaItem) -> QualityLine? = { null },
    private val betterQuality: (MediaItem) -> Flow<QualityLine?> = { emptyFlow() },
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
    private var focusShowsQuality = false
    private var page: Page? = null
    private var playingHero: Hero? = null
    private var settling: Job? = null
    private var lookingUpQuality: Job? = null
    private var followsPlaying = true
    private var imageLoaded: String? = null
    private var coloursLoaded: String? = null
    private var waitingForColours: Job? = null

    /* Per playlist uri, for the session: its first track's artwork, null when it has none. A failed read is not
       kept, so the playlist is asked again, after a reconnect for instance. */
    private val playlistArt = mutableMapOf<String, MediaImage?>()

    override fun focused(item: MediaItem, owner: Any, showsQuality: Boolean) {
        focusedItem = item
        focusOwner = owner
        focusShowsQuality = showsQuality
        if (page == null) settle()
    }

    override fun unfocused(owner: Any) {
        if (focusOwner !== owner) return
        focusedItem = null
        focusOwner = null
        if (page == null) settle()
    }

    /* `settled` where no focus will come and choose another hero: a screen used by touch. */
    fun setHeroOnTop(onTop: Boolean, settled: Boolean = false) {
        if (_heroOnTop.value == onTop) return
        _heroOnTop.value = onTop
        if (!onTop) {
            lookingUpQuality?.cancel()
            dropOldHero()
            advance()
            return
        }
        /* What another screen targeted is not this one's hero: the focus decides it, and the colours stay until then. */
        val current = _shown.value
        if (current == null) _target.value = null else _colours.value = current.smallArt
        settle(after = if (settled) Duration.ZERO else HERO_SETTLE)
    }

    /* An item's page is on top, and counts before any focus until it closes. Nothing is moving, so it does not wait
       to settle. The full item replaces the one the page opened with, and is not looked up again for the same artwork. */
    fun opened(uri: String, item: MediaItem) {
        val same = page?.uri == uri && page?.item?.art == item.art
        page = Page(uri, item)
        if (!same) settle(after = Duration.ZERO)
    }

    fun closed(uri: String) {
        if (page?.uri != uri) return
        page = null
        settle()
    }

    /* The top bar opened a screen and keeps focus, so there is no card to wait for: not the open page's item either. */
    fun openedFromBar() {
        stopSettling()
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
        stopSettling()
        waitingForColours?.cancel()
        focusedItem = null
        focusOwner = null
        page = null
        playingHero = null
        followsPlaying = true
        coloursLoaded = null
        playlistArt.clear()
        show(null)
    }

    private fun stopSettling() {
        settling?.cancel()
        lookingUpQuality?.cancel()
    }

    private fun settle(after: Duration = HERO_SETTLE) {
        stopSettling()
        val settled = scope.launch {
            delay(after)
            val open = page?.item
            val item = open ?: focusedItem
            val hero = item?.let { heroOf(it, withQuality = it.hasFormat && (open != null || !focusShowsQuality)) }
            followsPlaying = item == null
            show(hero ?: playingHero)
        }
        settling = settled
        val item = focusedItem?.takeIf { it.hasFormat && page == null && _heroOnTop.value && !focusShowsQuality } ?: return
        lookingUpQuality = scope.launch {
            betterQuality(item).filterNotNull().collect { found ->
                settled.join()
                addQuality(item, found)
            }
        }
    }

    /* Cancelling `settling` can let a lookup that waits for it go on, while the hero is still the one before. */
    private fun addQuality(item: MediaItem, quality: QualityLine) {
        val hero = _target.value?.takeIf { it.uri == item.uri } ?: return
        val complete = hero.copy(quality = quality)
        _target.value = complete
        if (_shown.value == hero) _shown.value = complete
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

    private suspend fun heroOf(item: MediaItem, withQuality: Boolean): Hero {
        val art = item.art ?: if (item.mediaType == MediaType.PLAYLIST) playlistFallback(item) else null
        return Hero(
            name = item.name,
            details = heroDetails(item),
            largeArt = art?.let { artUrl(it, ArtSize.S1024) },
            smallArt = art?.let { artUrl(it, ArtSize.S80) },
            quality = if (withQuality) quality(item) else null,
            uri = item.uri,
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
private class Page(val uri: String, val item: MediaItem)

/* Cards and track rows report focus here on the screens that follow it; elsewhere nothing is provided and they report nothing. */
interface FocusReporter {
    /* `owner` is the card or row itself: one item can stand in two shelves, and its data can change while it has focus.
       `showsQuality` is for one that shows the item's quality itself, so the hero does not repeat it. */
    fun focused(item: MediaItem, owner: Any, showsQuality: Boolean = false)
    fun unfocused(owner: Any)
}

val LocalFocusReporter = staticCompositionLocalOf<FocusReporter?> { null }

@Composable
fun Modifier.reportsFocus(item: MediaItem, showsQuality: Boolean = false): Modifier {
    val reporter = LocalFocusReporter.current ?: return this
    val owner = remember { Any() }
    return onFocusChanged { if (it.hasFocus) reporter.focused(item, owner, showsQuality) else reporter.unfocused(owner) }
}
