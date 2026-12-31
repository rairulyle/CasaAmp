package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlin.time.Duration.Companion.seconds

/** What became of the library, whoever changed it. */
sealed interface LibraryChange {
    data class Added(val item: MediaItem) : LibraryChange
    data class Removed(val item: MediaItem) : LibraryChange
    data class Updated(val item: MediaItem) : LibraryChange

    /** Anything can be different: the server tells of no single item while it reads a provider's library or takes a provider
     *  out, and what happened while there was no connection was never heard of. */
    data object Unheard : LibraryChange

    /** The lists that may hold other items now. */
    val outdated: Set<LibraryKind>
        get() = when (this) {
            is Added -> kindsWith(item.mediaType)
            is Removed -> kindsWith(item.mediaType)
            is Updated -> emptySet()
            Unheard -> LibraryKind.entries.toSet()
        }
}

private val musicKinds = setOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.TRACKS)

private val MediaType.ownKind: LibraryKind?
    get() = when (this) {
        MediaType.ARTIST -> LibraryKind.ARTISTS
        MediaType.ALBUM -> LibraryKind.ALBUMS
        MediaType.TRACK -> LibraryKind.TRACKS
        MediaType.PLAYLIST -> LibraryKind.PLAYLISTS
        MediaType.RADIO -> LibraryKind.RADIO
        MediaType.GENRE -> LibraryKind.GENRES
        MediaType.AUDIOBOOK -> LibraryKind.AUDIOBOOKS
        MediaType.PODCAST -> LibraryKind.PODCASTS
        MediaType.PODCAST_EPISODE, MediaType.FOLDER, MediaType.UNKNOWN -> null
    }

/* An artist, an album or a track brings the others along and takes them with it. */
private fun kindsWith(type: MediaType): Set<LibraryKind> = setOfNotNull(type.ownKind).let { own -> if (own.any(musicKinds::contains)) musicKinds else own }

/** Whether the list of `kind`, of which `loaded` is there, has to be read again. The server also says "updated" of an item it
 *  knew already and now counts as in the library, or no longer does. An artist that is not listed may only have no album. */
fun LibraryChange.outdates(kind: LibraryKind, loaded: PagedList.State<MediaItem>, filtered: Boolean): Boolean {
    if (this !is LibraryChange.Updated) return kind in outdated
    if (item.mediaType.ownKind != kind || !item.canBeInLibrary) return false
    if (loaded.items.any { it.uri == item.uri }) return !item.saysInLibrary
    return item.saysInLibrary && loaded.endReached && loaded.start == 0 && !filtered && kind != LibraryKind.ARTISTS
}

/** Whether what the page of `page` lists can be different now. */
fun LibraryChange.changesPageOf(page: MediaItem): Boolean {
    fun isOfPage(item: MediaItem) = item.uri == page.uri || (item.artists + listOfNotNull(item.album)).any(page::matches)
    return when (this) {
        is LibraryChange.Added -> isOfPage(item)
        is LibraryChange.Removed -> isOfPage(item)
        is LibraryChange.Updated -> page.mediaType == MediaType.PLAYLIST && item.uri == page.uri
        LibraryChange.Unheard -> true
    }
}

internal fun libraryChangeOf(event: Incoming.Event): LibraryChange? = when (event.event) {
    "media_item_added" -> event.changeOf(LibraryChange::Added)
    "media_item_updated" -> event.changeOf(LibraryChange::Updated)
    "media_item_deleted" -> event.changeOf(LibraryChange::Removed)
    "music_sync_completed", "providers_updated" -> LibraryChange.Unheard
    else -> null
}

private fun Incoming.Event.changeOf(change: (MediaItem) -> LibraryChange): LibraryChange = try {
    data?.let { change(maJson.decodeFromJsonElement(MediaItem.serializer(), it)) } ?: LibraryChange.Unheard
} catch (_: SerializationException) {
    LibraryChange.Unheard
}

/** The item as it is after `change`; null once it is gone. */
fun MediaItem.after(change: LibraryChange): MediaItem? = when {
    change is LibraryChange.Removed && uri == change.item.uri -> null
    change is LibraryChange.Updated && uri == change.item.uri -> change.item.withUsersOwnOf(this)
    else -> this
}

fun List<MediaItem>.after(change: LibraryChange): List<MediaItem> = mapNotNull { it.after(change) }

fun ArtistReleases.after(change: LibraryChange) = ArtistReleases(library.after(change), byProvider.mapValues { (_, albums) -> albums.after(change) })

fun AlbumRows.after(change: LibraryChange) = AlbumRows(versions.after(change), moreFromArtist.after(change))

fun TrackRows.after(change: LibraryChange) = TrackRows(similar.after(change), versions.after(change), albums.after(change))

fun GenreShelf.after(change: LibraryChange) = copy(items = items.after(change))

fun SearchResults.after(change: LibraryChange) = SearchResults(
    artists.after(change), albums.after(change), tracks.after(change), playlists.after(change), radio.after(change), audiobooks.after(change), podcasts.after(change),
)

/* One event goes to every user, so what is each user's own is not in it, or is another's; before 2.11 a like is everyone's. */
private fun MediaItem.withUsersOwnOf(shown: MediaItem) =
    copy(favorite = favorite ?: shown.favorite, fullyPlayed = shown.fullyPlayed, resumePositionMs = shown.resumePositionMs)

/* One action on the server can touch many items, each with an event of its own. */
private val changesRest = 1.seconds

/** Keeps something that shows the library as the server has it: `follow` puts a change in place at once and says whether
 *  the rest has to be read again, which `readAgain` does once for all changes that come together. */
suspend fun followLibrary(
    changes: Flow<LibraryChange>,
    connections: Flow<*>,
    follow: (LibraryChange) -> Boolean,
    readAgain: suspend () -> Unit,
) = coroutineScope {
    val outdated = Channel<Unit>(Channel.CONFLATED)
    launch {
        for (since in outdated) {
            delay(changesRest)
            outdated.tryReceive()
            readAgain()
        }
    }
    merge(changes, connections.map { LibraryChange.Unheard }).collect { if (follow(it)) outdated.trySend(Unit) }
}
