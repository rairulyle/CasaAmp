package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

val MediaItem.canBeLiked: Boolean
    get() = uri.isNotEmpty() && provider != EXTERNAL && mediaType !in neverLiked

/* The library keeps no podcast episodes, so none can be a favorite. */
private val neverLiked = setOf(MediaType.PODCAST_EPISODE, MediaType.FOLDER, MediaType.UNKNOWN)

/* What the server has said about likes, over what the lists that hold the items said: by the uri of
   the library's item, and which of those stands for an item of a service. */
data class KnownLikes(
    val canDislike: Boolean = false,
    private val favorites: Map<String, Boolean?> = emptyMap(),
    private val libraryUris: Map<String, String> = emptyMap(),
) {
    fun isLiked(item: MediaItem): Boolean = favoriteOf(item) == true

    fun isDisliked(item: MediaItem): Boolean = canDislike && favoriteOf(item) == false

    private fun favoriteOf(item: MediaItem): Boolean? =
        (libraryUris[item.uri] ?: item.uri).let { uri -> if (uri in favorites) favorites[uri] else item.favorite }

    internal fun knows(libraryUri: String) = libraryUri in favorites

    /* The last changed at the end. */
    internal val uris: List<String> get() = favorites.keys.toList()

    internal fun with(libraryUri: String, favorite: Boolean?) = copy(favorites = favorites - libraryUri + (libraryUri to favorite))

    internal fun only(uris: Set<String>) = copy(favorites = favorites.filterKeys { it in uris }, libraryUris = libraryUris.filterValues { it in uris })

    internal fun standingFor(item: MediaItem, libraryUri: String) = copy(libraryUris = libraryUris + (item.uri to libraryUri))
}

sealed interface LikeOutcome {
    data object Done : LikeOutcome

    /** The like also put the item in the library. */
    data object AddedToLibrary : LikeOutcome

    /** Nothing was sent: this server would tell `service` that the item is disliked. */
    data class WouldDislike(val service: String) : LikeOutcome

    /** The song of a radio station was not found, so the station is liked. */
    data object LikedStation : LikeOutcome
}

/* `favorite` true is a like and false a dislike, to be set or, not `on`, taken back. */
private data class Wish(val favorite: Boolean, val on: Boolean)

private class Service(val name: String, val rates: Set<MediaType>)

/* Before 2.11 the server passes a like that is taken back on as `set_favorite(False)`, which these two of its providers
   send as a dislike or a low rating, and nothing makes it neutral again. OpenSubsonic, the only other one that hears of
   likes there, takes its star off. */
private val dislikesInstead = mapOf(
    "apple_music" to Service("Apple Music", setOf(MediaType.ALBUM, MediaType.TRACK, MediaType.PLAYLIST)),
    "plex" to Service("Plex", setOf(MediaType.ALBUM, MediaType.TRACK)),
)

private const val READ_AGAIN = 100
private const val READ_AT_ONCE = 4

private val itemUri = Regex("(.+?)://([^/]+)/(.+)")

internal fun itemAt(uri: String): MediaItem? = itemUri.matchEntire(uri)?.destructured?.let { (provider, type, itemId) ->
    MediaType.entries.firstOrNull { it.name.lowercase() == type }?.let { MediaItem(itemId, provider, uri = uri, mediaType = it) }
}

/* Likes are Music Assistant's favourites: each user's own from 2.11, one set for the whole server before. Liking an item
   puts it in the library and tells the service it comes from; taking the like back leaves it in the library. A dislike,
   from 2.11, does not put it there. */
class Likes(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(nothingKnown())
    val known: StateFlow<KnownLikes> = _known.asStateFlow()

    /* What the last press on an item asked for, until it is so. */
    private val wanted = MutableStateFlow<Map<String, Wish>>(emptyMap())
    private val changing = MutableStateFlow<Map<String, Mutex>>(emptyMap())

    init {
        scope.launch { client.events.collect(::apply) }
        scope.launch { accountEnds(session.state, session.accounts).collect { _known.value = nothingKnown() } }
        scope.launch { session.state.newConnections().collectLatest { readAgain() } }
    }

    private fun nothingKnown() = KnownLikes(canDislike = client.serverHas(VERSION_2_11))

    private fun learn(what: KnownLikes.() -> KnownLikes) {
        val canDislike = client.serverHas(VERSION_2_11)
        _known.update { it.copy(canDislike = canDislike).what() }
    }

    /* A change made while there was no connection was never heard of. The lists that are open are older than what is known,
       so that stands until the server has answered. */
    private suspend fun readAgain() {
        learn { only(uris.takeLast(READ_AGAIN).toSet()) }
        known.value.uris.asReversed().mapNotNull(::itemAt).chunked(READ_AT_ONCE).forEach { items ->
            coroutineScope { items.forEach { launch { refresh(it) } } }
        }
    }

    /** Leaves an item that is already liked as it is. */
    suspend fun like(item: MediaItem): LikeOutcome = change(item) { Wish(true, on = true) }

    suspend fun toggle(item: MediaItem): LikeOutcome = change(item) { before -> Wish(true, on = before != Wish(true, on = true)) }

    /** Only for a server whose `KnownLikes.canDislike`. */
    suspend fun toggleDislike(item: MediaItem): LikeOutcome = change(item) { before -> Wish(false, on = before != Wish(false, on = true)) }

    private fun shownOn(item: MediaItem): Wish? = when {
        known.value.isLiked(item) -> Wish(true, on = true)
        known.value.isDisliked(item) -> Wish(false, on = true)
        else -> null
    }

    /* The server runs commands at the same time, so a press waits for the one before it on the same item, and only the
       last one's wish is then carried out. */
    private suspend fun change(item: MediaItem, next: (before: Wish?) -> Wish): LikeOutcome {
        val uri = item.uri
        wanted.update { it + (uri to next(it[uri] ?: shownOn(item))) }
        return changing.updateAndGet { if (uri in it) it else it + (uri to Mutex()) }.getValue(uri).withLock {
            val wish = wanted.value[uri] ?: return@withLock LikeOutcome.Done
            try {
                carryOut(item, wish)
            } finally {
                wanted.update { if (it[uri] == wish) it - uri else it }
            }
        }
    }

    private suspend fun carryOut(item: MediaItem, wish: Wish): LikeOutcome {
        val stored = client.libraryItemOf(item)
        val isNew = stored == null && item.provider != LIBRARY
        val outcome = when {
            (stored?.favorite == wish.favorite) == wish.on -> LikeOutcome.Done
            !wish.on -> takeBack(checkNotNull(stored))
            wish.favorite -> {
                sendLike(item)
                if (isNew) LikeOutcome.AddedToLibrary else LikeOutcome.Done
            }
            else -> {
                setFavorite(item, JsonPrimitive(false))
                LikeOutcome.Done
            }
        }
        refresh(item)
        return outcome
    }

    private suspend fun sendLike(item: MediaItem) {
        if (client.serverHas(VERSION_2_11)) {
            setFavorite(item, JsonPrimitive(true))
        } else {
            client.call("music/favorites/add_item", buildJsonObject { put("item", item.uri) })
        }
    }

    private suspend fun takeBack(stored: MediaItem): LikeOutcome {
        if (client.serverHas(VERSION_2_11)) {
            setFavorite(stored, JsonNull)
            return LikeOutcome.Done
        }
        stored.providerMappings.firstNotNullOfOrNull { dislikesInstead[it.providerDomain]?.takeIf { service -> stored.mediaType in service.rates } }
            ?.let { return LikeOutcome.WouldDislike(it.name) }
        client.call(
            "music/favorites/remove_item",
            buildJsonObject {
                put("media_type", stored.mediaType.name.lowercase())
                put("library_item_id", stored.itemId)
            },
        )
        return LikeOutcome.Done
    }

    private suspend fun setFavorite(item: MediaItem, favorite: JsonPrimitive) {
        client.call(
            "music/favorites/set_item",
            buildJsonObject {
                put("item", item.uri)
                put("favorite", favorite)
            },
        )
    }

    /* For an item whose own `favorite` may be old or missing: one in a queue, or one that only names an item. */
    suspend fun refresh(item: MediaItem) {
        if (!item.canBeLiked) return
        val found = attempt { listOf(client.libraryItemOf(item)) } ?: return
        learn { found.single()?.let { with(it.uri, it.favorite).standingFor(item, it.uri) } ?: with(item.uri, null) }
    }

    /* From 2.11 a changed item no longer says who likes it. Before, every change to an item sends it whole, a library
       sync thousands of them: those nobody likes are not worth keeping. */
    private fun apply(event: Incoming.Event) {
        val data = event.data as? JsonObject ?: return
        val uri = (data["uri"] as? JsonPrimitive)?.contentOrNull ?: return
        val favorite = (data["favorite"] as? JsonPrimitive)?.booleanOrNull
        when (event.event) {
            "favorite_updated" -> learn { with(uri, favorite) }
            "media_item_updated" ->
                if (!client.serverHas(VERSION_2_11)) learn { if (favorite == true || knows(uri)) with(uri, favorite) else this }
        }
    }
}
