package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.decodeList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

private const val PREFERENCE = "discover.rows"
private const val EARLIER_PREFERENCE = "discoverRowSettings"

/* Music Assistant's own apps cannot rename a row, and leave a preference alone that they do not know. */
private const val TITLES = "casaamp.home.titles"

private const val TIMELINE = "timeline"

/* Rows of the web app's Discover page that no server row stands for. */
private const val PLAYERS = "players"
private const val TOP_PICKS = "top_picks"
private const val GENRES = "genres"
private val earlierSwitches = mapOf("discoverPlayersEnabled" to PLAYERS, "discoverTopPicksEnabled" to TOP_PICKS, "discoverGenresEnabled" to GENRES)

@Serializable
internal data class RecommendationFolder(
    @SerialName("item_id") val itemId: String,
    val provider: String = "",
    val name: String = "",
    val uri: String = "",
    val subtitle: String? = null,
    val type: String = "",
    @SerialName("enabled_by_default") val enabledByDefault: Boolean = true,
) {
    val id: String get() = uri.ifEmpty { "$provider://folder/$itemId" }

    fun named(name: String?) = HomeRow(itemId, provider, name ?: this.name, subtitle, id, serverName = this.name, isTimeline = type == TIMELINE)
}

/* Home keys its rows by what they come from and the layout by uri, and a lazy list with two equal keys crashes. */
internal fun List<RecommendationFolder>.distinctRows() = distinctBy { it.provider to it.itemId }.distinctBy { it.id }

/* A row the server offers, and whether it is on Home. */
data class HomeRowChoice(val row: HomeRow, val shown: Boolean)

/* Which rows a user wants on Home and in what order, by uri: the preference in which Music Assistant's web and mobile
   apps keep their Discover page, and beside it the names given to rows here. */
internal data class HomeLayout(
    val hidden: List<String> = emptyList(),
    val shown: List<String> = emptyList(),
    val order: List<String> = emptyList(),
    val titles: Map<String, String> = emptyMap(),
) {
    fun choices(rows: List<RecommendationFolder>): List<HomeRowChoice> {
        val byId = rows.associateBy { it.id }
        return merged(byId.keys.toList(), order.filter { it in byId }).map(byId::getValue)
            .map { HomeRowChoice(it.named(titles[it.id]), shown = it.id !in hidden && (it.enabledByDefault || it.id in shown)) }
    }

    fun arrange(rows: List<RecommendationFolder>): List<HomeRow> = choices(rows).filter { it.shown }.map { it.row }

    fun with(id: String, shown: Boolean) =
        if (shown) copy(hidden = hidden - id, shown = (this.shown - id) + id) else copy(hidden = (hidden - id) + id, shown = this.shown - id)

    /* `ids` change places among themselves. All others stay where they are, those the server does not list now as well. */
    fun inOrder(ids: List<String>, offered: List<String>): HomeLayout {
        val all = merged(offered, order)
        if (ids.distinct() != ids || !all.containsAll(ids)) return this
        val moved = ids.iterator()
        return copy(order = all.map { if (it in ids) moved.next() else it })
    }

    fun titled(id: String, title: String?) = copy(titles = if (title == null) titles - id else titles + (id to title))

    /* A row the saved order does not know comes right after the row it follows in the server's own order. */
    private fun merged(offered: List<String>, saved: List<String>): List<String> = offered.foldIndexed(saved.distinct()) { index, placed, id ->
        if (id in placed) return@foldIndexed placed
        val at = if (index == 0) 0 else placed.indexOf(offered[index - 1]) + 1
        placed.take(at) + id + placed.drop(at)
    }
}

internal fun homeLayoutOf(user: JsonElement?): HomeLayout {
    val preferences = (user as? JsonObject)?.get("preferences") as? JsonObject ?: return HomeLayout()
    val titles = (preferences[TITLES] as? JsonObject).orEmpty().mapNotNull { (id, title) -> (title as? JsonPrimitive)?.contentOrNull?.let { id to it } }.toMap()
    val saved = preferences[PREFERENCE] as? JsonObject ?: return earlierLayoutOf(preferences).copy(titles = titles)
    fun uris(key: String) = decodeList<String>(saved[key])
    return HomeLayout(uris("hidden"), uris("shown"), uris("order"), titles)
}

/* What older web apps saved, a position and a switch for each row; it stands until the user edits the page in a newer one. */
private fun earlierLayoutOf(preferences: JsonObject): HomeLayout {
    val rows = (preferences[EARLIER_PREFERENCE] as? JsonObject).orEmpty().mapNotNull { (uri, value) ->
        val row = value as? JsonObject
        (row?.get("position") as? JsonPrimitive)?.doubleOrNull?.let { Triple(uri, it, (row["enabled"] as? JsonPrimitive)?.booleanOrNull) }
    }.sortedBy { (_, position) -> position }
    val off = earlierSwitches.filterKeys { (preferences[it] as? JsonPrimitive)?.booleanOrNull == false }.values
    return HomeLayout(
        hidden = off + rows.filter { (_, _, enabled) -> enabled == false }.map { it.first },
        order = if (rows.isEmpty()) emptyList() else listOf(PLAYERS, TOP_PICKS) + rows.map { it.first } + GENRES,
    )
}

/* The server replaces all the preferences of a user at once, so whatever else is in them goes back as it came. */
internal fun JsonObject.withHomeLayout(before: HomeLayout, after: HomeLayout): JsonObject {
    val rows = if (after.copy(titles = before.titles) == before) emptyMap() else mapOf(PREFERENCE to rowsJson(after))
    val kept = if (after.titles == before.titles) this else this - TITLES
    val titles = if (after.titles == before.titles || after.titles.isEmpty()) emptyMap() else mapOf(TITLES to JsonObject(after.titles.mapValues { JsonPrimitive(it.value) }))
    return JsonObject(kept + rows + titles)
}

private fun JsonObject.rowsJson(layout: HomeLayout): JsonObject {
    fun uris(uris: List<String>) = JsonArray(uris.map(::JsonPrimitive))
    return JsonObject((get(PREFERENCE) as? JsonObject).orEmpty() + mapOf("hidden" to uris(layout.hidden), "shown" to uris(layout.shown), "order" to uris(layout.order)))
}
