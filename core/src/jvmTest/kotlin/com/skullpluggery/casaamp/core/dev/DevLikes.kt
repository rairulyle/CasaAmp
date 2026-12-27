package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap

private const val ADDED_ID = 9_000

/* Who likes (true) and dislikes (false) what, by the uri of the library's item: each user's own as in 2.11, or one set for everyone as before.
   `tell` gets each change with the user it is for, null for everyone. */
internal class DevLikes(private val library: DevLibrary, private val perUser: Boolean, private val tell: (JsonObject, DevUser?) -> Unit) {
    private val likes = ConcurrentHashMap<String, Map<String, Boolean>>()

    /* Service items that a like or dislike put in the library; they get an id there but do not show in its lists. */
    private val added = ConcurrentHashMap<String, String>()

    private fun owner(user: DevUser) = if (perUser) user.username else ""

    private fun favorites(user: DevUser): Map<String, Boolean> =
        likes.getOrPut(owner(user)) { if (perUser && user.username != DEV_USERNAME) emptyMap() else library.likedAtStart.associateWith { true } }

    fun of(user: DevUser, liked: Boolean = true): Set<String> = favorites(user).filterValues { it == liked }.keys

    fun libraryItem(mediaType: String, itemId: String, provider: String): JsonObject? {
        val uri = "$provider://$mediaType/$itemId"
        added.entries.firstOrNull { (source, id) -> source == uri || (provider == LIBRARY && id == itemId) }
            ?.let { (source, id) -> return withId(library.fullItem(source), id) }
        return library.libraryItemOf(mediaType, itemId, provider)?.let { fullJson(it) }
    }

    fun set(user: DevUser, uri: String, favorite: Boolean?) {
        val (provider, mediaType, itemId) = library.partsOf(uri)
        val item = libraryItem(mediaType, itemId, provider) ?: run {
            library.fullItem(uri)
            if (favorite == null) return
            added[uri] = "${ADDED_ID + added.size}"
            checkNotNull(libraryItem(mediaType, itemId, provider))
        }
        val libraryUri = (item.getValue("uri") as JsonPrimitive).content
        likes[owner(user)] = favorites(user).let { if (favorite == null) it - libraryUri else it + (libraryUri to favorite) }
        val data = if (perUser) {
            buildJsonObject {
                put("uri", libraryUri)
                put("media_type", mediaType)
                put("item_id", item.getValue("item_id"))
                put("favorite", favorite)
                put("user_id", "casaamp-dev-${user.username}")
            }
        } else {
            JsonObject(item + ("favorite" to JsonPrimitive(favorite == true)))
        }
        tell(
            buildJsonObject {
                put("event", if (perUser) "favorite_updated" else "media_item_updated")
                put("object_id", libraryUri)
                put("data", data)
            },
            user.takeIf { perUser },
        )
    }

    /* Every item an answer holds, with the likes of the user who asks. */
    fun shown(answer: JsonElement?, user: DevUser): JsonElement? = answer?.let { withLikes(it, favorites(user)) }

    private fun withLikes(json: JsonElement, favorites: Map<String, Boolean>): JsonElement = when (json) {
        is JsonArray -> JsonArray(json.map { withLikes(it, favorites) })
        is JsonObject -> JsonObject(
            json.mapValues { (key, value) ->
                if (key == "favorite") JsonPrimitive(favorites[(json["uri"] as? JsonPrimitive)?.contentOrNull] ?: false.takeUnless { perUser }) else withLikes(value, favorites)
            },
        )
        else -> json
    }

    private fun withId(item: JsonObject, id: String): JsonObject {
        val mediaType = (item.getValue("media_type") as JsonPrimitive).content
        return JsonObject(item + mapOf("item_id" to JsonPrimitive(id), "provider" to JsonPrimitive(LIBRARY), "uri" to JsonPrimitive("$LIBRARY://$mediaType/$id")))
    }
}
