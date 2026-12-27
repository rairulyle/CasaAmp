package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.decodeList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

private const val PREFERENCE = "discover.rows"
private const val EARLIER_PREFERENCE = "discoverRowSettings"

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
    val preferences = (user as? JsonObject)?.get("preferences") as? JsonObject ?: return HomeLayout()
    val saved = preferences[PREFERENCE] as? JsonObject ?: return earlierLayoutOf(preferences[EARLIER_PREFERENCE] as? JsonObject)
    fun uris(key: String) = decodeList<String>(saved[key])
    return HomeLayout(uris("hidden"), uris("shown"), uris("order"))
}

/* What older web apps saved, a position and a switch for each row; it stands until the user edits the page in a newer one. */
private fun earlierLayoutOf(settings: JsonObject?): HomeLayout {
    val rows = settings.orEmpty().mapNotNull { (uri, value) ->
        val row = value as? JsonObject
        (row?.get("position") as? JsonPrimitive)?.doubleOrNull?.let { Triple(uri, it, (row["enabled"] as? JsonPrimitive)?.booleanOrNull) }
    }.sortedBy { (_, position) -> position }
    return HomeLayout(hidden = rows.filter { (_, _, enabled) -> enabled == false }.map { it.first }, order = rows.map { it.first })
}
