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
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What became of the library, whoever changed it. */
sealed interface LibraryChange {
    data class Added(val item: MediaItem) : LibraryChange
    data class Removed(val item: MediaItem) : LibraryChange
    data class Updated(val item: MediaItem) : LibraryChange

    /** The user's own like or dislike, which `item` names with its `favorite`. Before 2.11 it comes as an update. */
    data class Liked(val item: MediaItem) : LibraryChange

    /** `item` was played, or left part way; it is only named. */
    data class Played(val item: MediaItem) : LibraryChange

    /** A provider has other recommendations. */
    data object Recommended : LibraryChange

    /** Anything can be different: the server tells of no single item while it reads a provider's library or takes a provider
     *  out, and what happened while there was no connection was never heard of. */
    data object Unheard : LibraryChange

    /** The lists that may hold other items now. */
    val outdated: Set<LibraryKind>
        get() = when (this) {
            is Added -> kindsWith(item.mediaType)
            is Removed -> kindsWith(item.mediaType)
            is Updated, is Liked, is Played, Recommended -> emptySet()
            Unheard -> LibraryKind.entries.toSet()
        }
}

/** Whether something has to be read again. PERHAPS is for what the server says of thousands of items while it looks up their
 *  details, and which only sometimes means that one came or went. */
enum class Outdated { NO, PERHAPS, YES }

private fun yesIf(condition: Boolean) = if (condition) Outdated.YES else Outdated.NO

private fun perhapsIf(condition: Boolean) = if (condition) Outdated.PERHAPS else Outdated.NO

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
 *  knew already and now counts as in the library, or no longer does. */
fun LibraryChange.outdates(kind: LibraryKind, loaded: List<MediaItem>, order: SortOrder, likedOnly: Boolean): Outdated {
    fun shown(item: MediaItem) = loaded.firstOrNull { it.uri == item.uri }
    return when (this) {
        is LibraryChange.Updated -> {
            val before = shown(item)
            val belongs = item.saysInLibrary && !(likedOnly && item.favorite == false)
            when {
                item.mediaType.ownKind != kind || !item.canBeInLibrary -> Outdated.NO
                before == null -> perhapsIf(belongs)
                else -> yesIf(!belongs || item.name != before.name)
            }
        }
        is LibraryChange.Liked -> yesIf(likedOnly && item.mediaType.ownKind == kind && (shown(item) != null) != (item.favorite == true))
        is LibraryChange.Played -> yesIf(order.followsPlays && item.mediaType.ownKind == kind)
        else -> yesIf(kind in outdated)
    }
}

/* The server says that these were updated when they have other tracks, or another number of episodes. */
private val otherContents = setOf(MediaType.PLAYLIST, MediaType.PODCAST)

/** Whether what the page of `page` lists can be different now. */
fun LibraryChange.changesPageOf(page: MediaItem): Boolean {
    fun isOfPage(item: MediaItem) = item.uri == page.uri || (item.artists + listOfNotNull(item.album)).any(page::matches)
    return when (this) {
        is LibraryChange.Added -> isOfPage(item)
        is LibraryChange.Removed -> isOfPage(item)
        is LibraryChange.Updated -> page.mediaType in otherContents && item.uri == page.uri
        is LibraryChange.Liked, is LibraryChange.Played, LibraryChange.Recommended -> false
        LibraryChange.Unheard -> true
    }
}

/** What the server's events say of the library. The tasks come as a whole at each step of any of them, so what they were
 *  doing before is kept. */
internal class LibraryEvents {
    private var readingEpisodes = false

    fun changeOf(event: Incoming.Event): LibraryChange? = when (event.event) {
        "media_item_added" -> event.changeOf(LibraryChange::Added)
        "media_item_updated" -> event.changeOf(LibraryChange::Updated)
        "media_item_deleted" -> event.changeOf(LibraryChange::Removed)
        "favorite_updated" -> event.named()?.let(LibraryChange::Liked)
        "playlog_updated" -> event.named()?.let(LibraryChange::Played)
        "provider_event" -> LibraryChange.Recommended.takeIf { (event.data as? JsonObject)?.text("event") == "recommendations_updated" }
        "tasks_updated" -> LibraryChange.Unheard.takeIf { endsReadingEpisodes(event.data) }
        "music_sync_completed", "providers_updated" -> LibraryChange.Unheard
        else -> null
    }

    /* Nothing else tells that the server went to look for new episodes. */
    private fun endsReadingEpisodes(tasks: JsonElement?): Boolean {
        val status = (tasks as? JsonArray).orEmpty().filterIsInstance<JsonObject>().firstOrNull { it.text("id") == READING_EPISODES }?.text("status")
        val before = readingEpisodes
        readingEpisodes = status == "running" || status == "pending"
        return before && (status == "success" || status == "partial_success")
    }
}

/* From 2.11: the task that finds the newest episode of every podcast in the library, every six hours. */
private const val READING_EPISODES = "recommendations_refresh_latest_episodes"

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

/* Of an event that names an item by its uri alone. */
private fun Incoming.Event.named(): MediaItem? = (data as? JsonObject)?.let { told ->
    told.text("uri")?.let(::itemAt)?.copy(favorite = (told["favorite"] as? JsonPrimitive)?.booleanOrNull)
}

private fun Incoming.Event.changeOf(change: (MediaItem) -> LibraryChange): LibraryChange = try {
    data?.let { change(maJson.decodeFromJsonElement(MediaItem.serializer(), it)) } ?: LibraryChange.Unheard
} catch (_: SerializationException) {
    LibraryChange.Unheard
}

/** The item as it is after `change`; null once it is gone. */
fun MediaItem.after(change: LibraryChange): MediaItem? = when {
    change is LibraryChange.Liked && uri == change.item.uri -> copy(favorite = change.item.favorite)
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

/* The server's own rows are of what the library has, by any of its ids; what a service recommends it still has. The newest
   episodes go with their podcast. */
private fun HomeRow.loses(item: MediaItem, removed: MediaItem): Boolean =
    if (isOfLibrary) removed.matches(item) || showsNewestEpisodes && item.podcast?.let(removed::matches) == true else item.uri == removed.uri

/** What the row shows after `change`. */
fun HomeRow.after(change: LibraryChange, items: List<MediaItem>): List<MediaItem> =
    if (change is LibraryChange.Removed) items.filterNot { loses(it, change.item) } else items.after(change)

/** Whether the row, which shows `items`, has to be read again. A random pick stays until nobody knows what became of it. */
fun LibraryChange.outdates(row: HomeRow, items: List<MediaItem>): Outdated {
    fun shows(item: MediaItem) = items.any { item.matches(it) || row.showsNewestEpisodes && it.podcast?.let(item::matches) == true }
    return when (this) {
        LibraryChange.Unheard -> Outdated.YES
        is LibraryChange.Added, is LibraryChange.Played, LibraryChange.Recommended -> yesIf(!row.isRandom)
        is LibraryChange.Removed -> yesIf(!row.isRandom && shows(item))
        is LibraryChange.Liked -> yesIf(row.isOfFavorites)
        is LibraryChange.Updated -> when {
            row.isOfFavorites && shows(item) -> yesIf(item.favorite == false)
            row.isOfFavorites -> perhapsIf(item.favorite == true)
            !row.showsNewestEpisodes || item.mediaType != MediaType.PODCAST -> Outdated.NO
            shows(item) -> yesIf(!item.saysInLibrary)
            else -> perhapsIf(item.saysInLibrary)
        }
    }
}

/* One action on the server can touch many items, each with an event of its own. */
private val changesRest = 1.seconds

/* While the server goes on about items of which none came or went. */
private val longestRest = 1.minutes

/** Keeps something that shows the library as the server has it: `follow` puts a change in place at once and says whether
 *  the rest has to be read again, which `readAgain` does once for all changes that come together. */
suspend fun followLibrary(
    changes: Flow<LibraryChange>,
    connections: Flow<*>,
    follow: (LibraryChange) -> Outdated,
    readAgain: suspend () -> Unit,
) = coroutineScope {
    val surely = Channel<Unit>(Channel.CONFLATED)
    val perhaps = Channel<Unit>(Channel.CONFLATED)
    launch {
        var rest = changesRest
        while (true) {
            val sure = select {
                surely.onReceive { true }
                perhaps.onReceive { false }
            }
            delay(changesRest)
            surely.tryReceive()
            perhaps.tryReceive()
            readAgain()
            if (sure) continue
            rest = minOf(rest * 2, longestRest)
            if (withTimeoutOrNull(rest) { surely.receive() } != null) surely.trySend(Unit)
            if (perhaps.tryReceive().isSuccess) perhaps.trySend(Unit) else rest = changesRest
        }
    }
    merge(changes, connections.map { LibraryChange.Unheard }).collect {
        when (follow(it)) {
            Outdated.NO -> Unit
            Outdated.PERHAPS -> perhaps.trySend(Unit)
            Outdated.YES -> surely.trySend(Unit)
        }
    }
}
