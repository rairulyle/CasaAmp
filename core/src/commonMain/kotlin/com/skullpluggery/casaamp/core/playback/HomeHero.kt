package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.library.matches
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* What stands at the top of Home, page by page: what plays, then a few items of the shelves. Without pages the first one is
   still on its way. */
data class HomeHero(val pages: List<HeroPage> = emptyList())

sealed interface HeroPage {
    /* What a page is known by from one hero to the next. */
    val key: String
    val showsStarting: Boolean

    data class Track(val title: String, val byline: String, val isPlaying: Boolean, override val showsStarting: Boolean = false) : HeroPage {
        override val key get() = PLAYING_KEY
    }

    /* `shelf` is the name of the shelf the item is of, which says why it stands there. */
    data class Suggestion(val shelf: String, val item: MediaItem, override val showsStarting: Boolean = false) : HeroPage {
        override val key get() = item.uri
    }
}

private const val PLAYING_KEY = "playing"

/* As many as someone goes through with a thumb or a remote before a shelf is the quicker way. */
const val HERO_SUGGESTIONS = 5

/* `items` is null while they load. */
data class HeroShelf(val name: String, val items: List<MediaItem>?)

/* `shelves` is null while it is not known which there are; `asked` is what was asked for here and is not heard yet. No hero where there is nothing to show. */
fun homeHeroOf(nowPlaying: NowPlaying?, shelves: List<HeroShelf>?, asked: AskedMusic? = null): HomeHero? {
    val playing = nowPlaying?.takeIf { it.hasTrack }
    val track = playing?.run { HeroPage.Track(title, artist.ifEmpty { subtitle }, isPlaying, showsStarting) }
    val askedFor = (asked as? AskedMusic.Media)?.uris?.singleOrNull()
    val suggested = shelves?.let { heroSuggestions(it, playing) }.orEmpty().map { it.copy(showsStarting = it.item.uri == askedFor) }
    val pages = listOfNotNull(track) + suggested
    val awaited = shelves == null || shelves.any { it.items == null }
    return HomeHero(pages).takeIf { pages.isNotEmpty() || awaited }
}

/* One item of each shelf in turn, so that no shelf fills the hero, without what plays and without what has no artwork to
   fill it with. A shelf that still loads ends the list for now: pages are only ever added behind those that are there. */
private fun heroSuggestions(shelves: List<HeroShelf>, playing: NowPlaying?): List<HeroPage.Suggestion> {
    val loaded = shelves.takeWhile { it.items != null }
    val allLoaded = loaded.size == shelves.size
    val offered = loaded.map { shelf -> shelf.name to shelf.items.orEmpty().filter { it.isForTheHero && !playing.covers(it) } }
    val withArt = inTurn(offered.map { (name, items) -> name to items.filter { it.art != null } }, allLoaded)
    return if (withArt.isEmpty() && allLoaded) inTurn(offered, allLoaded) else withArt
}

private fun inTurn(shelves: List<Pair<String, List<MediaItem>>>, allLoaded: Boolean): List<HeroPage.Suggestion> {
    val rounds = if (allLoaded) HERO_SUGGESTIONS else 1
    return (0 until rounds).fold(emptyList()) { taken, _ ->
        shelves.fold(taken) { pages, (name, items) ->
            val next = items.firstOrNull { item -> pages.none { it.item.matches(item) } }.takeIf { pages.size < HERO_SUGGESTIONS }
            if (next == null) pages else pages + HeroPage.Suggestion(name, next)
        }
    }
}

private val MediaItem.isForTheHero: Boolean get() = mediaType != MediaType.FOLDER && mediaType != MediaType.UNKNOWN

/* The track itself, its album, or what it is played from. */
private fun NowPlaying?.covers(item: MediaItem): Boolean =
    this != null && listOfNotNull(playingItem, albumPage, playingFrom?.page).any { it.matches(item) }

/* Which page to show when the pages change under the one at `current`. The first one stays the first, whatever it shows.
   Another is followed to its new place, and one that is gone, as it plays now, gives way to the first. */
fun heroPageAfter(before: List<HeroPage>, after: List<HeroPage>, current: Int): Int {
    if (current == 0) return 0
    val key = before.getOrNull(current)?.key ?: return 0
    return after.indexOfFirst { it.key == key }.coerceAtLeast(0)
}

/* The compact player would only repeat a hero that shows the track with its own play button. */
fun compactPlayerShown(onHome: Boolean, hero: HomeHero?, page: Int, heroInView: Boolean): Boolean =
    !(onHome && heroInView && hero?.pages?.getOrNull(page) is HeroPage.Track)
