package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.decodeList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private const val PREFERENCE = "discover.rows"

@Serializable
internal data class RecommendationFolder(
    @SerialName("item_id") val itemId: String,
    val provider: String = "",
    val name: String = "",
    val uri: String = "",
    val subtitle: String? = null,
    @SerialName("enabled_by_default") val enabledByDefault: Boolean = true,
) {
    val id: String get() = uri.ifEmpty { "$provider://folder/$itemId" }
}

/* Which rows a user wants on Home and in what order, by uri: the preference in which Music Assistant's web and mobile
   apps keep their Discover page. Only ever read here: a write replaces every preference of the user at once. */
internal data class HomeLayout(
    val hidden: List<String> = emptyList(),
    val shown: List<String> = emptyList(),
    val order: List<String> = emptyList(),
) {
    /* A row the saved order does not know comes right after the row it follows in the server's own order. */
    fun arrange(rows: List<RecommendationFolder>): List<RecommendationFolder> {
        val byId = rows.associateBy { it.id }
        val ids = byId.keys.toList()
        val saved = order.distinct().filter { it in byId }
        val arranged = ids.foldIndexed(saved) { index, placed, id ->
            if (id in placed) return@foldIndexed placed
            val at = if (index == 0) 0 else placed.indexOf(ids[index - 1]) + 1
            placed.take(at) + id + placed.drop(at)
        }
        return arranged.map(byId::getValue).filter { it.id !in hidden && (it.enabledByDefault || it.id in shown) }
    }
}

internal fun homeLayoutOf(user: JsonElement?): HomeLayout {
    val saved = ((user as? JsonObject)?.get("preferences") as? JsonObject)?.get(PREFERENCE) as? JsonObject ?: return HomeLayout()
    fun uris(key: String) = decodeList<String>(saved[key])
    return HomeLayout(uris("hidden"), uris("shown"), uris("order"))
}
