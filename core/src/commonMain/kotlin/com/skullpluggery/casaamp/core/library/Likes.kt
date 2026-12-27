package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.InFlight
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

val MediaItem.canBeLiked: Boolean
    get() = uri.isNotEmpty() && provider != EXTERNAL && mediaType != MediaType.FOLDER && mediaType != MediaType.UNKNOWN

/* What the server has said about likes since the lists that hold the items were loaded: by the uri of the library's
   item, and which of those stands for an item of a service. */
data class KnownLikes(private val liked: Map<String, Boolean> = emptyMap(), private val libraryUris: Map<String, String> = emptyMap()) {
    fun isLiked(item: MediaItem): Boolean = liked[libraryUris[item.uri] ?: item.uri] ?: item.favorite

    internal fun knows(libraryUri: String) = libraryUri in liked

    internal fun with(libraryUri: String, isLiked: Boolean) = copy(liked = liked + (libraryUri to isLiked))

    internal fun standingFor(item: MediaItem, libraryUri: String) = copy(libraryUris = libraryUris + (item.uri to libraryUri))
}

/* Likes are Music Assistant's favourites: each user's own from 2.11, one set for the whole server before. Liking an item
   puts it in the library and tells the service it comes from; taking the like back leaves it in the library. */
class Likes(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(KnownLikes())
    val known: StateFlow<KnownLikes> = _known.asStateFlow()
    private val changes = InFlight<Boolean>()

    init {
        scope.launch { client.events.collect(::apply) }
        scope.launch { accountEnds(session.state, session.accounts).collect { _known.value = KnownLikes() } }
    }

    /** True when the like also put the item in the library. */
    suspend fun toggle(item: MediaItem): Boolean {
        var added = false
        changes.send(item.uri, known.value.isLiked(item), Boolean::not) { like ->
            val before = if (item.provider == LIBRARY) item else libraryItem(item)
            when {
                client.serverHas(VERSION_2_11) -> client.call(
                    "music/favorites/set_item",
                    buildJsonObject {
                        put("item", item.uri)
                        put("favorite", if (like) JsonPrimitive(true) else JsonNull)
                    },
                )
                like -> client.call("music/favorites/add_item", buildJsonObject { put("item", item.uri) })
                before != null -> client.call(
                    "music/favorites/remove_item",
                    buildJsonObject {
                        put("media_type", item.mediaType.name.lowercase())
                        put("library_item_id", before.itemId)
                    },
                )
            }
            added = like && before == null
            refresh(item)
        }
        return added
    }

    /* For an item whose own `favorite` may be old or missing: one in a queue, or one that only names an item. */
    suspend fun refresh(item: MediaItem) {
        if (!item.canBeLiked) return
        val found = attempt { libraryItem(item) } ?: return
        _known.update { it.with(found.uri, found.favorite).standingFor(item, found.uri) }
    }

    private suspend fun libraryItem(item: MediaItem): MediaItem? {
        val reply = client.call(
            "music/get_library_item",
            buildJsonObject {
                put("media_type", item.mediaType.name.lowercase())
                put("item_id", item.itemId)
                put("provider_instance_id_or_domain", item.provider)
            },
        ) as? JsonObject ?: return null
        return runCatching { maJson.decodeFromJsonElement(MediaItem.serializer(), reply) }.getOrNull()
    }

    /* From 2.11 a changed item no longer says who likes it. Before, every change to an item sends it whole, a library
       sync thousands of them: those nobody likes are not worth keeping. */
    private fun apply(event: Incoming.Event) {
        val data = event.data as? JsonObject ?: return
        val uri = (data["uri"] as? JsonPrimitive)?.contentOrNull ?: return
        val isLiked = (data["favorite"] as? JsonPrimitive)?.booleanOrNull == true
        when (event.event) {
            "favorite_updated" -> _known.update { it.with(uri, isLiked) }
            "media_item_updated" ->
                if (!client.serverHas(VERSION_2_11)) _known.update { if (isLiked || it.knows(uri)) it.with(uri, isLiked) else it }
        }
    }
}
