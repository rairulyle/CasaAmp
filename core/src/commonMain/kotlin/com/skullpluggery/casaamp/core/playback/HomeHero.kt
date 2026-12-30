package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaItem

/* What stands at the top of Home on a device used by touch. */
sealed interface HomeHero {
    data class Track(val title: String, val byline: String, val isPlaying: Boolean, val showsStarting: Boolean = false) : HomeHero

    /* `shelf` is the name of the shelf the item is the first of, which says why it stands there. */
    data class Suggestion(val shelf: String, val item: MediaItem, val showsStarting: Boolean = false) : HomeHero

    /* Something will stand there once the first shelf has its items. */
    data object Awaited : HomeHero
}

/* `items` is null while they load. */
data class HeroShelf(val name: String, val items: List<MediaItem>?)

/* `shelves` is null while it is not known which there are; `asked` is what was asked for here and is not heard yet. No hero where there is nothing to show. */
fun homeHeroOf(nowPlaying: NowPlaying?, shelves: List<HeroShelf>?, asked: AskedMusic? = null): HomeHero? {
    if (nowPlaying != null && nowPlaying.hasTrack) {
        return HomeHero.Track(nowPlaying.title, nowPlaying.artist.ifEmpty { nowPlaying.subtitle }, nowPlaying.isPlaying, nowPlaying.showsStarting)
    }
    if (shelves == null) return HomeHero.Awaited
    val first = shelves.firstOrNull { it.items?.isEmpty() != true } ?: return null
    val item = first.items?.first() ?: return HomeHero.Awaited
    return HomeHero.Suggestion(first.name, item, showsStarting = (asked as? AskedMusic.Media)?.uris == listOf(item.uri))
}

/* The compact player at the bottom would only repeat a hero that shows the track with its own play button. In a bar at the
   top it stays, as the destinations beside it would move. */
fun compactPlayerShown(atBottom: Boolean, onHome: Boolean, hero: HomeHero?, heroInView: Boolean): Boolean =
    !(atBottom && onHome && hero is HomeHero.Track && heroInView)
