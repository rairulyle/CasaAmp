package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.INVALID_DATA
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.providers.PlaylistMaker
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.isAtLeast
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

data class HomeRow(
    val itemId: String,
    val provider: String,
    val name: String,
    val subtitle: String?,
) {
    internal val isOwn: Boolean get() = provider == LIBRARY_ROWS

    /* Another pick each time it is read. */
    internal val isRandom: Boolean get() = isOwn && (itemId.startsWith("random_") || itemId == "favorite_playlists")

    internal val isOfFavorites: Boolean get() = isOwn && "favorite" in itemId

    internal val showsNewestEpisodes: Boolean get() = isOwn && itemId == "latest_episodes"
}

/* `hasMore`: the server cut the row short, and `fullRow` lists the rest. */
data class RowItems(val items: List<MediaItem>, val hasMore: Boolean)

data class SearchResults(
    val artists: List<MediaItem>,
    val albums: List<MediaItem>,
    val tracks: List<MediaItem>,
    val playlists: List<MediaItem>,
    val radio: List<MediaItem>,
    val audiobooks: List<MediaItem> = emptyList(),
    val podcasts: List<MediaItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = listOf(artists, albums, tracks, playlists, radio, audiobooks, podcasts).all { it.isEmpty() }
}

enum class LibraryKind(val path: String, val sorts: SortSection) {
    ARTISTS("artists", SortSection.LIBRARY_ARTISTS),
    ALBUMS("albums", SortSection.LIBRARY_ALBUMS),
    PLAYLISTS("playlists", SortSection.LIBRARY_PLAYLISTS),
    TRACKS("tracks", SortSection.LIBRARY_TRACKS),
    RADIO("radios", SortSection.LIBRARY_RADIO),
    GENRES("genres", SortSection.LIBRARY_GENRES),
    AUDIOBOOKS("audiobooks", SortSection.LIBRARY_AUDIOBOOKS),
    PODCASTS("podcasts", SortSection.LIBRARY_PODCASTS),
}

/* What a genre holds of one kind. */
data class GenreShelf(val type: MediaType, val items: List<MediaItem>)

/* 2.10 has a sort key of its own for the artist of an album and of a track. */
internal fun LibraryKind.orderBy(order: SortOrder): String = when {
    order != SortOrder.ARTIST -> checkNotNull(order.orderBy) { "$path has no order $order" }
    this == LibraryKind.TRACKS -> "track_artist_name"
    else -> "album_artist_name"
}

/* From 2.11 the server cuts the lists of an artist, album or playlist at 500 unless asked for 0, which means all.
   Before that they took no limit and ignore one. */
private const val NO_LIMIT = 0

/* From 2.11 a music service can list an artist's releases about a hundred at a time, less the audiobooks among them,
   and no limit gives only those loaded so far. A request past them, newest first, loads at most two pages more. */
private const val FEWEST_OF_A_FULL_PAGE = 50
private const val OLDER_RELEASES = 500
private const val MOST_OLDER_REQUESTS = 10
const val LIBRARY = "library"

internal const val VERSION_2_11 = "2.11.0"
private const val ARTIST_ALBUMS = "music/artists/artist_albums"
private const val APPEARS_ON_LIMIT = 50
private const val SIMILAR_LIMIT = 20
private const val SHELF_LIMIT = 25
private const val FIRST_PLAYLISTS = 500
private const val MOST_AT_ONCE = 500

private const val BROWSE = "music/browse"
private const val PARENT_FOLDER = ".."
private const val ROOT_FOLDER = "root"
private const val PATH_START = "://"

/* The server asks the music service while the app waits, and 2.10 answers with a folder of any size at once. */
private val folderTimeout = 2.minutes

/* 2.11 sends a playlist or the episodes of a podcast in one reply once it has read all of it; 2.10 sends chunks as it reads. */
private val wholeListTimeout = 2.minutes

/* The provider of the server's own rows, the only ones it cuts, at this many items. Any other row comes whole. */
private const val LIBRARY_ROWS = "recommendations"
private const val LIBRARY_ROW_LIMIT = 10

private val handledTypes = setOf(
    MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST, MediaType.TRACK, MediaType.RADIO, MediaType.AUDIOBOOK, MediaType.PODCAST, MediaType.PODCAST_EPISODE,
)

private val sourced = setOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.PLAYLISTS, LibraryKind.TRACKS)

private val searchedTypes = listOf("artist", "album", "track", "playlist", "radio", "audiobook", "podcast")

/* Screens key cards by uri, and a lazy list with two equal keys crashes. Track lists of albums and
   playlists are keyed by position, since a playlist can hold a track twice. */
private fun List<MediaItem>.distinctUris() = distinctBy { it.uri }

/* The uri the server gives a folder has the folder's own id only, and names a service by its domain: playing it can miss
   the folder, or find another account's. The path is read back whole from this one. */
private fun MediaItem.asListed(): MediaItem? = when {
    mediaType in handledTypes -> this
    mediaType != MediaType.FOLDER || name == PARENT_FOLDER || path == null || PATH_START !in path -> null
    else -> copy(name = name.ifBlank { itemId }, uri = path.replaceFirst(PATH_START, "${PATH_START}folder/"))
}

private fun MediaItem.isFrom(source: SourceOption): Boolean =
    source.provider == null || provider != LIBRARY || providerMappings.any { it.providerInstance in source.instances }

private fun typePath(mediaType: MediaType): String? = when (mediaType) {
    MediaType.ARTIST -> LibraryKind.ARTISTS.path
    MediaType.ALBUM -> LibraryKind.ALBUMS.path
    MediaType.TRACK -> LibraryKind.TRACKS.path
    MediaType.PLAYLIST -> LibraryKind.PLAYLISTS.path
    MediaType.RADIO -> LibraryKind.RADIO.path
    MediaType.GENRE -> LibraryKind.GENRES.path
    MediaType.AUDIOBOOK -> LibraryKind.AUDIOBOOKS.path
    MediaType.PODCAST -> LibraryKind.PODCASTS.path
    MediaType.PODCAST_EPISODE, MediaType.FOLDER, MediaType.UNKNOWN -> null
}

private val MaClient.server: ServerInfo? get() = (state.value as? ConnectionState.Connected)?.server

internal fun MaClient.serverHas(version: String) = server?.isAtLeast(version) == true

/* Null when the library does not have it. */
internal suspend fun MaClient.libraryItemOf(item: MediaItem): MediaItem? = itemOrNull(
    "music/get_library_item",
    buildJsonObject {
        put("media_type", item.mediaType.name.lowercase())
        put("item_id", item.itemId)
        put("provider_instance_id_or_domain", item.provider)
    },
)

internal suspend fun MaClient.itemOrNull(command: String, args: JsonObject): MediaItem? {
    val reply = call(command, args) as? JsonObject ?: return null
    return try {
        maJson.decodeFromJsonElement(MediaItem.serializer(), reply)
    } catch (_: SerializationException) {
        throw MaException(errorCode = INVALID_DATA, details = null)
    }
}

class LibraryRepository(private val client: MaClient, private val decoding: CoroutineDispatcher = Dispatchers.Default) {
    /* Told by 2.11 when anything about the signed-in user changes, the home layout and the menu included. */
    val userChanges: Flow<Unit> = client.events.filter { it.event == "user_updated" }.map {}

    private val knownEmpty = MutableStateFlow(EmptyItems())

    /* Ids are each server's own, so what was found on another one is left out. */
    val emptyItems: Flow<EmptyItems> = combine(client.state.filterIsInstance<ConnectionState.Connected>(), knownEmpty) { state, known -> known.of(state.server.serverId) }

    /* Reads the rows for one user, whose last known layout stands in for one that cannot be read. */
    fun homeRowsReader(): suspend () -> List<HomeRow> {
        var layout = HomeLayout()
        return {
            coroutineScope {
                val user = async { attempt { homeLayoutOf(client.call("auth/me")) } }
                val reply = client.call("music/recommendations")
                user.await()?.let { layout = it }
                decoded { layout.arrange(decodeList(reply)).map { HomeRow(it.itemId, it.provider, it.name, it.subtitle) } }
            }
        }
    }

    suspend fun rowItems(row: HomeRow): RowItems {
        val reply = client.call(
            "music/recommendations/items",
            buildJsonObject {
                put("provider", row.provider)
                put("item_id", row.itemId)
            },
        )
        val cut = row.provider == LIBRARY_ROWS && rawSizeOf(reply) >= LIBRARY_ROW_LIMIT
        return RowItems(row.inLibrary(decoded { handledItems(reply) }), hasMore = cut && client.serverHas(VERSION_2_11))
    }

    /* A row past the server's cut, from 2.11. The listing starts with a folder that leads back up, and a row the server
       could not read has nothing else. */
    suspend fun fullRow(row: HomeRow, offset: Int, limit: Int): Page<MediaItem> {
        val reply = client.call(
            BROWSE,
            buildJsonObject {
                put("path", "discover://${row.provider}/${row.itemId}")
                put("limit", limit)
                put("offset", offset)
            },
        )
        val items = decoded { handledItems(reply) }
        if (offset == 0 && items.isEmpty()) throw invalidData()
        return Page(row.inLibrary(items), rawSizeOf(reply))
    }

    /* The server keeps the newest episodes it found, for up to six hours, also of a podcast that has left the library since. */
    private suspend fun HomeRow.inLibrary(items: List<MediaItem>): List<MediaItem> {
        if (!showsNewestEpisodes || items.isEmpty()) return items
        val podcasts = attempt { allOf(LibraryKind.PODCASTS) } ?: return items
        return items.filter { episode -> episode.podcast?.let { of -> podcasts.any { it.matches(of) } } != false }
    }

    private tailrec suspend fun allOf(kind: LibraryKind, before: List<MediaItem> = emptyList(), offset: Int = 0): List<MediaItem> {
        val page = library(kind, offset, MOST_AT_ONCE)
        val items = before + page.items
        return if (page.rawSize < MOST_AT_ONCE) items else allOf(kind, items, offset + page.rawSize)
    }

    /* Where browsing starts: a folder for each provider that has any, or the one item it has. Live inputs, which the server
       lists beside them, are left out: the app cannot play one. */
    suspend fun browseRoot(providers: ProviderNames): List<MediaItem> {
        val reply = client.call(BROWSE, timeout = folderTimeout)
        return decoded { browsedItems(reply).filter { it.path == null || providers.canBrowse(it.path.substringBefore(PATH_START)) } }
    }

    /* The pages of one folder. 2.10 knows no pages: it is asked once, for the whole folder. */
    fun folderPages(path: String): suspend (offset: Int, limit: Int) -> Page<MediaItem> {
        var whole: List<MediaItem>? = null
        return { offset, limit ->
            if (client.serverHas(VERSION_2_11)) {
                val reply = browse(path) {
                    put("limit", limit)
                    put("offset", offset)
                }
                if (offset == 0) learnEmptyFolder(path, reply)
                decoded { Page(browsedItems(reply), rawSizeOf(reply)) }
            } else {
                val items = whole ?: browse(path).also { learnEmptyFolder(path, it) }.let { reply -> decoded { browsedItems(reply) } }.also { whole = it }
                items.drop(offset).take(limit).let { Page(it, it.size) }
            }
        }
    }

    /* An empty folder has only the way back up. A provider that is gone answers with the way back to the start, which says
       nothing about the folder. */
    private fun learnEmptyFolder(path: String, reply: JsonElement?) {
        val only = (reply as? JsonArray)?.singleOrNull() as? JsonObject
        if (only?.text("item_id") == ROOT_FOLDER) return
        learnEmpty { read(folderPlace(path), empty = only?.text("name") == PARENT_FOLDER) }
    }

    private suspend fun browse(path: String, page: JsonObjectBuilder.() -> Unit = {}): JsonElement? = client.call(
        BROWSE,
        buildJsonObject {
            put("path", path)
            page()
        },
        timeout = folderTimeout,
    )

    private fun browsedItems(reply: JsonElement?) = decodeList<MediaItem>(reply).mapNotNull { it.asListed() }.distinctUris()

    private fun handledItems(reply: JsonElement?) = decodeList<MediaItem>(reply).filter { it.mediaType in handledTypes }.distinctUris()

    private fun rawSizeOf(reply: JsonElement?) = (reply as? JsonArray)?.size ?: 0

    suspend fun library(
        kind: LibraryKind,
        offset: Int,
        limit: Int,
        order: SortOrder = kind.sorts.default,
        likedOnly: Boolean = false,
        source: SourceOption? = null,
        seed: Int? = null,
    ): Page<MediaItem> {
        val reply = client.call(
            "music/${kind.path}/library_items",
            buildJsonObject {
                put("limit", limit)
                put("offset", offset)
                put("order_by", kind.orderBy(order))
                if (seed != null) put("random_seed", seed)
                putFilter(kind, likedOnly, source)
            },
        )
        return decoded { Page(decodeList<MediaItem>(reply).distinctUris(), rawSizeOf(reply)) }
    }

    suspend fun offeredKinds(): List<LibraryKind> = offeredKindsOf(client.call("auth/me"))

    /* The music providers this kind of library item comes from, each found by asking for one item. */
    suspend fun librarySources(kind: LibraryKind, providers: ProviderNames): List<SourceOption> = coroutineScope {
        providers.musicSources().takeIf { kind in sourced && it.size > 1 }.orEmpty()
            .map { source -> async { source.takeIf { attempt { library(kind, 0, 1, source = source) }?.items?.isNotEmpty() == true } } }
            .awaitAll()
            .filterNotNull()
    }

    /* A liked artist shows even when none of its albums is in the library. Genres that nothing has, and those of podcasts
       and audiobooks, are left out. */
    private fun JsonObjectBuilder.putFilter(kind: LibraryKind, likedOnly: Boolean, source: SourceOption?) {
        if (kind == LibraryKind.GENRES) {
            put("hide_empty", true)
            put("content_type", "music")
        }
        if (likedOnly) put("favorite", true) else if (kind == LibraryKind.ARTISTS) put("album_artists_only", true)
        if (source != null) putJsonArray("provider") { source.instances.forEach(::add) }
    }

    /* Where each letter begins in the list `library` gives for the same order. Empty for a list the server has no index of. */
    suspend fun letterIndex(kind: LibraryKind, order: SortOrder, likedOnly: Boolean = false, source: SourceOption? = null): List<LetterStart> {
        if (!hasLetterIndex(kind, order, client.server)) return emptyList()
        val reply = client.call(
            "music/${kind.path}/letter_index",
            buildJsonObject {
                put("sort_field", "sort_name")
                put("sort_direction", if (order == SortOrder.NAME_Z_TO_A) "desc" else "asc")
                putFilter(kind, likedOnly, source)
            },
        )
        return decoded { decodeList(reply) }
    }

    /* 2.10 leaves what the library has out of a search of one service, so the library is always asked too, and what it has
       from elsewhere is dropped here. The two take turns in the reply, so twice the limit has enough of the service. */
    suspend fun search(query: String, source: SourceOption? = null, limit: Int = 10): SearchResults {
        val reply = client.call(
            "music/search",
            buildJsonObject {
                put("search_query", query)
                put("limit", if (source?.provider == null) limit else 2 * limit)
                putJsonArray("media_types") { searchedTypes.forEach(::add) }
                if (source != null) putJsonArray("providers") { setOf(LIBRARY, source.key).forEach(::add) }
            },
        ) as? JsonObject
        fun group(key: String) = decodeList<MediaItem>(reply?.get(key)).distinctUris().filter { source == null || it.isFrom(source) }.take(limit)
        return decoded {
            SearchResults(group("artists"), group("albums"), group("tracks"), group("playlists"), group("radio"), group("audiobooks"), group("podcasts"))
        }
    }

    suspend fun item(mediaType: MediaType, itemId: String, provider: String): MediaItem {
        val path = typePath(mediaType) ?: throw invalidData()
        val reply = client.call("music/$path/get", itemArgs(itemId, provider)) ?: throw invalidData()
        return decoded {
            try {
                maJson.decodeFromJsonElement(MediaItem.serializer(), reply)
            } catch (_: SerializationException) {
                throw invalidData()
            }
        }
    }

    suspend fun libraryItemOf(item: MediaItem): MediaItem? = client.libraryItemOf(item)

    suspend fun albumTracks(itemId: String, provider: String): List<MediaItem> =
        children("music/albums/album_tracks", itemId, provider).alsoLearnIfEmpty(MediaType.ALBUM, itemId, provider)

    /* Both rows come together, so that neither pushes the other down under the user. One that fails is empty. */
    suspend fun albumRows(album: MediaItem, listsArtistAlbums: (String) -> Boolean = { true }): AlbumRows = coroutineScope {
        val versions = async { attempt { children("music/albums/album_versions", album.itemId, album.provider) } }
        val releases = album.artistPage?.let { artist ->
            attempt {
                artistReleases(artist.itemId, artist.provider, { attempt { item(MediaType.ARTIST, artist.itemId, artist.provider) } }, listsArtistAlbums)
            }
        }
        albumRowsOf(album, versions.await().orEmpty(), releases ?: ArtistReleases(emptyList()), SHELF_LIMIT)
    }

    /* All rows come together, as those of an album do. One that fails is empty. */
    suspend fun trackRows(track: MediaItem): TrackRows = coroutineScope {
        val similar = async { attempt { children("music/tracks/similar_tracks", track.itemId, track.provider, SHELF_LIMIT) } }
        val albums = async { attempt { children("music/tracks/track_albums", track.itemId, track.provider) } }
        val versions = attempt { children("music/tracks/track_versions", track.itemId, track.provider) }.orEmpty().take(SHELF_LIMIT)
        val inLibrary = versions.filter { it.provider != LIBRARY }
            .map { version -> async { attempt { client.libraryItemOf(version) } } }
            .awaitAll()
            .filterNotNull()
        trackRowsOf(track, similar.await().orEmpty(), versions, inLibrary, albums.await().orEmpty())
    }

    suspend fun artistAlbums(itemId: String, provider: String): List<MediaItem> {
        val listed = children(ARTIST_ALBUMS, itemId, provider)
        val mayHaveOlder = provider != LIBRARY && listed.size >= FEWEST_OF_A_FULL_PAGE && client.serverHas(VERSION_2_11)
        return (if (mayHaveOlder) withOlderReleases(itemId, provider, listed) else listed).distinctUris()
    }

    /* What is loaded stands when a request for more fails, as the server keeps what a service gave before it failed. */
    private tailrec suspend fun withOlderReleases(
        itemId: String,
        provider: String,
        loaded: List<MediaItem>,
        requestsLeft: Int = MOST_OLDER_REQUESTS,
    ): List<MediaItem> {
        if (requestsLeft == 0) return loaded
        val older = attempt {
            children(ARTIST_ALBUMS, itemId, provider, OLDER_RELEASES) {
                put("offset", loaded.size)
                put("sort_field", "release_date")
                put("sort_direction", "desc")
            }
        }
        return if (older.isNullOrEmpty()) loaded else withOlderReleases(itemId, provider, loaded + older, requestsLeft - 1)
    }

    /* The server's top tracks; without any (an artist only in local files, say), the artist's own tracks. */
    suspend fun artistTopTracks(itemId: String, provider: String): ArtistTracks {
        val top = children("music/artists/top_tracks", itemId, provider)
        return artistTracksOf(top, if (top.isEmpty()) artistTracks(itemId, provider) else emptyList())
    }

    /* The artist's albums as Music Assistant's own pages list them: the library's (`artist_albums` of the library
       item), then each provider the artist is mapped to that can list them (`artist_albums` of that mapping),
       which includes albums not in the library. `artist` gives the full artist, whose mappings name the providers;
       the item's own listing does not wait for it. An artist opened from a provider item comes back as its library
       item when it is in the library: its library listing is read too. A provider that fails is left out, as the
       server leaves out a provider that fails its top tracks. */
    suspend fun artistReleases(
        itemId: String,
        provider: String,
        artist: suspend () -> MediaItem?,
        listsArtistAlbums: (String) -> Boolean = { true },
    ): ArtistReleases = coroutineScope {
        val own = async { artistAlbums(itemId, provider) }
        val full = artist()
        val libraryId = full?.takeIf { provider != LIBRARY && it.provider == LIBRARY }?.itemId
        val library = libraryId?.let { id -> async { optional { artistAlbums(id, LIBRARY) } } }
        val providers = full?.providerMappings.orEmpty()
            .filter { it.providerInstance != provider && it.providerDomain != provider && listsArtistAlbums(it.providerInstance) }
            .distinctBy { it.providerInstance }
            .map { mapping -> async { mapping.providerInstance to optional { artistAlbums(mapping.itemId, mapping.providerInstance) } } }
        val ownAlbums = own.await()
        val listings = providers.awaitAll().toMap()
        val libraryAlbums = if (provider == LIBRARY) ownAlbums else library?.await().orEmpty()
        val byProvider = if (provider == LIBRARY) listings else mapOf(provider to ownAlbums) + listings
        decoded { ArtistReleases(libraryAlbums, byProvider).also { it.all } }
    }

    /* A lost connection still fails the page, so that it loads again on the next one. */
    private suspend fun optional(listing: suspend () -> List<MediaItem>): List<MediaItem> = try {
        listing()
    } catch (_: MaException) {
        emptyList()
    } catch (_: NoReplyException) {
        emptyList()
    }

    suspend fun artistTracks(itemId: String, provider: String): List<MediaItem> =
        children("music/artists/artist_tracks", itemId, provider)

    /* Newest first. The server knows them only for an artist in the library. */
    suspend fun appearsOn(itemId: String, provider: String): List<MediaItem> =
        if (provider == LIBRARY && client.serverHas(VERSION_2_11)) {
            children("music/artists/artist_appears_on", itemId, provider, APPEARS_ON_LIMIT).distinctUris()
        } else {
            emptyList()
        }

    /* Empty unless one of the artist's services, or a plugin, knows any. */
    suspend fun similarArtists(itemId: String, provider: String): List<MediaItem> =
        children("music/artists/similar_artists", itemId, provider, SIMILAR_LIMIT)
            .filter { it.provider != EXTERNAL && !(it.itemId == itemId && it.provider == provider) }
            .distinctUris()

    suspend fun playlistTracks(itemId: String, provider: String): List<MediaItem> =
        children("music/playlists/playlist_tracks", itemId, provider, timeout = wholeListTimeout()).alsoLearnIfEmpty(MediaType.PLAYLIST, itemId, provider)

    private fun wholeListTimeout() = wholeListTimeout.takeIf { client.serverHas(VERSION_2_11) }

    /* Newest first, which 2.10 leaves to the app. */
    suspend fun podcastEpisodes(itemId: String, provider: String): List<MediaItem> =
        children("music/podcasts/podcast_episodes", itemId, provider, timeout = wholeListTimeout()).sortedByDescending { it.position ?: 0 }
            .alsoLearnIfEmpty(MediaType.PODCAST, itemId, provider)

    private fun List<MediaItem>.alsoLearnIfEmpty(mediaType: MediaType, itemId: String, provider: String) =
        also { learnEmpty { read(ItemPlace(mediaType, provider, itemId), empty = isEmpty()) } }

    private fun learnEmpty(what: EmptyItems.() -> EmptyItems) {
        val server = (client.state.value as? ConnectionState.Connected)?.server?.serverId ?: return
        knownEmpty.update { it.of(server).what() }
    }

    /* Reads the contents of what may hold nothing, and of what was empty before. */
    suspend fun checkEmpty(item: MediaItem) {
        val server = (client.state.value as? ConnectionState.Connected)?.server?.serverId ?: return
        if (knownEmpty.value.of(server).contentsOf(item) == Contents.SOME) return
        attempt {
            when (item.mediaType) {
                MediaType.ALBUM -> albumTracks(item.itemId, item.provider)
                MediaType.PLAYLIST -> playlistTracks(item.itemId, item.provider)
                MediaType.PODCAST -> podcastEpisodes(item.itemId, item.provider)
                else -> Unit
            }
        }
    }

    /* Without a limit Music Assistant 2.11 sends the first 500; 2.10 sends all in chunks of 500, of which only the
       first is read. */
    suspend fun firstPlaylistTracks(itemId: String, provider: String): List<MediaItem> {
        val reply = client.callFirstChunk("music/playlists/playlist_tracks", itemArgs(itemId, provider))
        return decoded { decodeList(reply) }
    }

    /* A sample of what the library has of a genre, each kind apart. */
    suspend fun genreShelves(itemId: String, provider: String): List<GenreShelf> {
        val reply = client.call("music/genres/overview", JsonObject(itemArgs(itemId, provider) + ("limit" to JsonPrimitive(SHELF_LIMIT))))
        return decoded {
            (reply as? JsonArray).orEmpty()
                .map { row -> decodeList<MediaItem>((row as? JsonObject)?.get("items")).filter { it.mediaType in handledTypes }.distinctUris() }
                .mapNotNull { items -> items.firstOrNull()?.let { GenreShelf(it.mediaType, items) } }
        }
    }

    /* The playlists this user can add a track to, the last played first. `is_editable` is about the playlist alone. */
    suspend fun editablePlaylists(): List<MediaItem> = coroutineScope {
        val rights = async { attempt { client.playlistRights() } }
        val playlists = library(LibraryKind.PLAYLISTS, 0, FIRST_PLAYLISTS, SortOrder.RECENTLY_PLAYED).items.filter { it.isEditable }
        playlists.filter { rights.await()?.mayAddTo(it.access) != false }
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    /* The server does this in the background. It leaves out a track the playlist already has, which it knows by the exact
       uri in playlists of its own: the library's uri, where there is one, keeps one track from going in under two. */
    suspend fun addToPlaylist(playlist: MediaItem, track: MediaItem) {
        val stored = if (track.provider == LIBRARY) null else attempt { client.libraryItemOf(track) }
        client.call(
            "music/playlists/add_playlist_tracks",
            buildJsonObject {
                put("db_playlist_id", playlist.itemId)
                putJsonArray("uris") { add((stored ?: track).uri) }
            },
        )
        learnEmpty { without(playlist) }
    }

    /** Null for a name that is blank or that the server refuses. */
    suspend fun createPlaylist(name: String, on: PlaylistMaker): MediaItem? {
        val wanted = name.trim().ifEmpty { return null }
        return try {
            client.itemOrNull(
                "music/playlists/create_playlist",
                buildJsonObject {
                    put("name", wanted)
                    putJsonArray("media_types") { add("track") }
                    put("provider_instance_or_domain", on.instanceId)
                },
            )
        } catch (e: MaException) {
            if (e.errorCode == INVALID_DATA) null else throw e
        }
    }

    private suspend fun children(
        command: String,
        itemId: String,
        provider: String,
        limit: Int = NO_LIMIT,
        timeout: Duration? = null,
        page: JsonObjectBuilder.() -> Unit = {},
    ): List<MediaItem> {
        val args = buildJsonObject {
            put("limit", limit)
            page()
        }
        val reply = client.call(command, JsonObject(itemArgs(itemId, provider) + args), timeout = timeout)
        return decoded { decodeList(reply) }
    }

    private suspend fun <T> decoded(decode: () -> T): T = withContext(decoding) { decode() }

    private fun invalidData() = MaException(errorCode = INVALID_DATA, details = null)

    private fun itemArgs(itemId: String, provider: String) = buildJsonObject {
        put("item_id", itemId)
        put("provider_instance_id_or_domain", provider)
    }
}
