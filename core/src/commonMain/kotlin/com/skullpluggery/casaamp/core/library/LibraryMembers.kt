package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val kept = setOf(
    MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK, MediaType.PLAYLIST, MediaType.RADIO, MediaType.AUDIOBOOK, MediaType.PODCAST,
)

val MediaItem.canBeInLibrary: Boolean get() = uri.isNotEmpty() && provider != EXTERNAL && mediaType in kept

/* The server also keeps a row for what only goes with something saved, such as the artist of a saved track, so an item of the
   library's own is not always in it. What is liked is. */
private val MediaItem.saysInLibrary: Boolean get() = favorite == true || providerMappings.any { it.inLibrary == true }

/* The library's id of an item that left it names nothing any more, so it goes back in by the id of a service that has it. */
private val MediaItem.uriToAdd: String
    get() = providerMappings.takeIf { provider == LIBRARY }?.run { firstOrNull { it.available } ?: firstOrNull() }
        ?.let { "${it.providerInstance}://${mediaType.name.lowercase()}/${it.itemId}" }
        ?: uri

/* What the server has said about being in the library, over what the lists that hold the items said. */
data class KnownMembers(private val byUri: Map<String, Boolean> = emptyMap()) {
    /** Null for what the library cannot hold. */
    fun isInLibrary(item: MediaItem): Boolean? = if (item.canBeInLibrary) byUri[item.uri] ?: item.saysInLibrary else null

    internal fun with(uris: Collection<String>, member: Boolean) = KnownMembers(byUri + uris.associateWith { member })
}

/* What goes with an item that leaves the library. DELETED is for a playlist that Music Assistant itself keeps: it is then
   nowhere any more. */
enum class Removal { ITEM, WITH_TRACKS, WITH_ALBUMS_AND_TRACKS, DELETED }

private const val BUILT_IN = "builtin"

val MediaItem.removal: Removal
    get() = when {
        mediaType == MediaType.ARTIST -> Removal.WITH_ALBUMS_AND_TRACKS
        mediaType == MediaType.ALBUM -> Removal.WITH_TRACKS
        mediaType == MediaType.PLAYLIST && isEditable && providerMappings.any { it.providerDomain == BUILT_IN } -> Removal.DELETED
        else -> Removal.ITEM
    }

data class LibraryChange(val item: MediaItem, val added: Boolean) {
    /* The lists that are no longer right, besides the one that `item` itself leaves. */
    val outdated: Set<LibraryKind>
        get() = when (item.mediaType) {
            MediaType.ARTIST -> if (added) setOf(LibraryKind.ARTISTS) else setOf(LibraryKind.ALBUMS, LibraryKind.TRACKS)
            MediaType.ALBUM -> if (added) setOf(LibraryKind.ALBUMS, LibraryKind.ARTISTS, LibraryKind.TRACKS) else setOf(LibraryKind.TRACKS)
            MediaType.TRACK -> if (added) setOf(LibraryKind.TRACKS, LibraryKind.ALBUMS, LibraryKind.ARTISTS) else emptySet()
            else -> if (added) setOfNotNull(ownKind) else emptySet()
        }

    private val ownKind: LibraryKind?
        get() = when (item.mediaType) {
            MediaType.PLAYLIST -> LibraryKind.PLAYLISTS
            MediaType.RADIO -> LibraryKind.RADIO
            MediaType.AUDIOBOOK -> LibraryKind.AUDIOBOOKS
            MediaType.PODCAST -> LibraryKind.PODCASTS
            else -> null
        }
}

class LibraryMembers(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(KnownMembers())
    val known: StateFlow<KnownMembers> = _known.asStateFlow()

    /* Of what was removed here, by its library uri: a list may hold it without the services that have it. */
    private val waysBack = MutableStateFlow(emptyMap<String, String>())

    private val _changes = MutableSharedFlow<LibraryChange>(extraBufferCapacity = 16)

    /** What this app added and removed. */
    val changes: SharedFlow<LibraryChange> = _changes.asSharedFlow()

    init {
        scope.launch {
            accountEnds(session.state, session.accounts).collect {
                _known.value = KnownMembers()
                waysBack.value = emptyMap()
            }
        }
    }

    /* For an item that may be older than a change, or that does not say. */
    suspend fun refresh(item: MediaItem) {
        if (!item.canBeInLibrary) return
        val found = attempt { listOf(client.libraryItemOf(item)) } ?: return
        learn(item, found.single(), found.single()?.saysInLibrary == true)
    }

    suspend fun add(item: MediaItem) {
        val stored = client.itemOrNull("music/library/add_item", buildJsonObject { put("item", waysBack.value[item.uri] ?: item.uriToAdd) })
        changed(item, stored, added = true)
    }

    suspend fun remove(item: MediaItem) {
        val stored = client.libraryItemOf(item)
        if (stored != null) {
            waysBack.update { it + (stored.uri to stored.uriToAdd) }
            client.call(
                "music/library/remove_item",
                buildJsonObject {
                    put("media_type", stored.mediaType.name.lowercase())
                    put("library_item_id", stored.itemId)
                },
            )
        }
        changed(item, stored, added = false)
    }

    /** For what came into the library in another way, such as a like or a playlist that was made. */
    fun changed(item: MediaItem, stored: MediaItem?, added: Boolean) {
        learn(item, stored, added)
        _changes.tryEmit(LibraryChange(stored ?: item, added))
    }

    private fun learn(item: MediaItem, stored: MediaItem?, member: Boolean) =
        _known.update { it.with(listOfNotNull(item.uri, stored?.uri), member) }
}
