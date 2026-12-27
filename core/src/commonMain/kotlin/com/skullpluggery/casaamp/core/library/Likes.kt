package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    get() = uri.isNotEmpty() && provider != EXTERNAL && mediaType != MediaType.FOLDER && mediaType != MediaType.UNKNOWN

/* What the server has said about likes on one connection, over what the lists that hold the items said: by the uri of
   the library's item, and which of those stands for an item of a service. */
data class KnownLikes(
    internal val connection: Int? = null,
    private val liked: Map<String, Boolean> = emptyMap(),
    private val libraryUris: Map<String, String> = emptyMap(),
) {
    fun isLiked(item: MediaItem): Boolean = liked[libraryUris[item.uri] ?: item.uri] ?: item.favorite

    internal fun knows(libraryUri: String) = libraryUri in liked

    internal fun with(libraryUri: String, isLiked: Boolean) = copy(liked = liked + (libraryUri to isLiked))

    internal fun standingFor(item: MediaItem, libraryUri: String) = copy(libraryUris = libraryUris + (item.uri to libraryUri))
}

sealed interface LikeOutcome {
    data object Done : LikeOutcome

    /** The like also put the item in the library. */
    data object AddedToLibrary : LikeOutcome

    /** Nothing was sent: this server would tell `service` that the item is disliked. */
    data class WouldDislike(val service: String) : LikeOutcome
}

private class Service(val name: String, val rates: Set<MediaType>)

/* Before 2.11 the server passes a like that is taken back on as `set_favorite(False)`, which these two of its providers
   send as a dislike or a low rating, and nothing makes it neutral again. OpenSubsonic, the only other one that hears of
   likes there, takes its star off. */
private val dislikesInstead = mapOf(
    "apple_music" to Service("Apple Music", setOf(MediaType.ALBUM, MediaType.TRACK, MediaType.PLAYLIST)),
    "plex" to Service("Plex", setOf(MediaType.ALBUM, MediaType.TRACK)),
)

/* Likes are Music Assistant's favourites: each user's own from 2.11, one set for the whole server before. Liking an item
   puts it in the library and tells the service it comes from; taking the like back leaves it in the library. */
class Likes(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(KnownLikes())
    val known: StateFlow<KnownLikes> = _known.asStateFlow()

    /* What the last press on an item asked for, until it is so. */
    private val wanted = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val changing = MutableStateFlow<Map<String, Mutex>>(emptyMap())

    init {
        scope.launch { client.events.collect(::apply) }
        scope.launch { accountEnds(session.state, session.accounts).collect { _known.value = KnownLikes() } }
        /* A change made while there was no connection was never heard of. */
        scope.launch { session.state.newConnections().collect { learn { this } } }
    }

    private fun learn(what: KnownLikes.() -> KnownLikes) {
        val connection = (client.state.value as? ConnectionState.Connected)?.seq
        _known.update { (if (it.connection == connection) it else KnownLikes(connection)).what() }
    }

    /* The server runs commands at the same time, so a press waits for the one before it on the same item, and only the
       last one's wish is then carried out. */
    suspend fun toggle(item: MediaItem): LikeOutcome {
        val uri = item.uri
        wanted.update { it + (uri to !(it[uri] ?: known.value.isLiked(item))) }
        return changing.updateAndGet { if (uri in it) it else it + (uri to Mutex()) }.getValue(uri).withLock {
            val like = wanted.value[uri] ?: return@withLock LikeOutcome.Done
            try {
                set(item, like)
            } finally {
                wanted.update { if (it[uri] == like) it - uri else it }
            }
        }
    }

    private suspend fun set(item: MediaItem, like: Boolean): LikeOutcome {
        val stored = client.libraryItemOf(item)
        val isNew = stored == null && item.provider != LIBRARY
        val outcome = when {
            (stored?.favorite ?: false) == like -> LikeOutcome.Done
            like -> {
                sendLike(item)
                if (isNew) LikeOutcome.AddedToLibrary else LikeOutcome.Done
            }
            else -> takeBack(checkNotNull(stored))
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
        learn { found.single()?.let { with(it.uri, it.favorite).standingFor(item, it.uri) } ?: with(item.uri, false) }
    }

    /* From 2.11 a changed item no longer says who likes it. Before, every change to an item sends it whole, a library
       sync thousands of them: those nobody likes are not worth keeping. */
    private fun apply(event: Incoming.Event) {
        val data = event.data as? JsonObject ?: return
        val uri = (data["uri"] as? JsonPrimitive)?.contentOrNull ?: return
        val isLiked = (data["favorite"] as? JsonPrimitive)?.booleanOrNull == true
        when (event.event) {
            "favorite_updated" -> learn { with(uri, isLiked) }
            "media_item_updated" ->
                if (!client.serverHas(VERSION_2_11)) learn { if (isLiked || knows(uri)) with(uri, isLiked) else this }
        }
    }
}
