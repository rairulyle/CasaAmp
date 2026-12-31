package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlaylistAccess
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.accountEnds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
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
internal val MediaItem.saysInLibrary: Boolean get() = favorite == true || providerMappings.any { it.inLibrary == true }

/* All that a list can know the item by: the library's id, and those of the services that have it. */
private val MediaItem.uris: List<String>
    get() = listOf(uri) + providerMappings.flatMap { mapping ->
        setOf(mapping.providerInstance, mapping.providerDomain).map { "$it://${mediaType.name.lowercase()}/${mapping.itemId}" }
    }

/* The library's id of an item that left it names nothing any more, so it goes back in by the id of a service that has it. */
private val MediaItem.uriToAdd: String
    get() = providerMappings.takeIf { provider == LIBRARY }?.run { firstOrNull { it.available } ?: firstOrNull() }
        ?.let { "${it.providerInstance}://${mediaType.name.lowercase()}/${it.itemId}" }
        ?: uri

/** Off: on the server it takes an album's tracks and an artist's albums along, deletes a playlist of Music Assistant's own for
 * good, and can take the item out of the user's account at a music service. All that it needs is here. */
const val REMOVAL_FROM_LIBRARY = false

/* What the server has said about being in the library, over what the lists that hold the items said. */
data class KnownMembers internal constructor(
    private val byUri: Map<String, Boolean>,
    private val rights: PlaylistRights?,
    private val accessByUri: Map<String, PlaylistAccess?>,
) {
    constructor() : this(emptyMap(), null, emptyMap())

    /** Null for what the library cannot hold. */
    fun isInLibrary(item: MediaItem): Boolean? = if (item.canBeInLibrary) byUri[item.uri] ?: item.saysInLibrary else null

    /** `isInLibrary` for what offers to change it: null also for what is in it and is not to be removed. */
    fun changeable(item: MediaItem, offersRemoval: Boolean = REMOVAL_FROM_LIBRARY): Boolean? =
        isInLibrary(item).takeUnless { it == true && !(offersRemoval && mayRemove(item)) }

    /* `isEditable` is no part of it: a playlist followed on a service cannot be edited, and can be removed. */
    private fun mayRemove(item: MediaItem) =
        item.mediaType != MediaType.PLAYLIST || rights?.mayManage(item.access ?: accessByUri[item.uri]) != false

    internal fun with(uris: Collection<String>, member: Boolean, access: PlaylistAccess?) =
        copy(byUri = byUri + uris.associateWith { member }, accessByUri = if (access == null) accessByUri else accessByUri + uris.associateWith { access })

    /* The server tells of thousands of these, most of them about nothing that was asked. */
    internal fun updatedBy(item: MediaItem) = if (item.uri in byUri) with(item.uris, item.saysInLibrary, item.access) else this

    internal fun with(rights: PlaylistRights?) = copy(rights = rights)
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

/* An artist that is removed takes each album and track along with an event of its own. */
private const val CHANGES_AT_ONCE = 1_024

class LibraryMembers(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(KnownMembers())
    val known: StateFlow<KnownMembers> = _known.asStateFlow()

    /* Of what was removed here, by its library uri: a list may hold it without the services that have it. */
    private val waysBack = MutableStateFlow(emptyMap<String, String>())

    private val _changes = MutableSharedFlow<LibraryChange>(extraBufferCapacity = CHANGES_AT_ONCE)

    val changes: SharedFlow<LibraryChange> = _changes.asSharedFlow()

    init {
        scope.launch { LibraryEvents().run { client.events.mapNotNull(::changeOf).collect(::tell) } }
        scope.launch {
            accountEnds(session.state, session.accounts).collect {
                _known.value = KnownMembers()
                waysBack.value = emptyMap()
            }
        }
        scope.launch {
            session.state.mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged().collectLatest {
                val rights = attempt { client.playlistRights() }
                _known.update { it.with(rights) }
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
        _changes.tryEmit((stored ?: item).let { if (added) LibraryChange.Added(it) else LibraryChange.Removed(it) })
    }

    private fun tell(change: LibraryChange) {
        when (change) {
            is LibraryChange.Added -> _known.update { it.with(change.item.uris, change.item.saysInLibrary, change.item.access) }
            is LibraryChange.Removed -> _known.update { it.with(change.item.uris, member = false, access = null) }
            is LibraryChange.Updated -> _known.update { it.updatedBy(change.item) }
            is LibraryChange.Liked, is LibraryChange.Played, LibraryChange.Recommended, LibraryChange.Unheard -> Unit
        }
        _changes.tryEmit(change)
    }

    private fun learn(item: MediaItem, stored: MediaItem?, member: Boolean) =
        _known.update { it.with(listOfNotNull(item.uri, stored?.uri), member, stored?.access) }
}
