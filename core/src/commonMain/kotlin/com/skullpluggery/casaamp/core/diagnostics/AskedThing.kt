package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.ENDLESS_MIX_PROVIDER
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val LIBRARY = "library"
private const val SCHEME = "://"
private val kinds = MediaType.entries.filter { it != MediaType.UNKNOWN }.map { it.name.lowercase() }.toSet()

private class Uri(val kind: String, val provider: String)

/* `<provider instance>://<kind>/<id>`; the id goes no further. */
private fun uriOf(text: String): Uri {
    val rest = text.substringAfter(SCHEME, "")
    val instance = text.substringBefore(SCHEME)
    if (instance == ENDLESS_MIX_PROVIDER && SCHEME in rest) return uriOf(rest.substringAfter('/')).let { Uri("endless mix of ${it.kind}", it.provider) }
    return Uri(rest.substringBefore('/').takeIf(kinds::contains) ?: "item", codeOf(instance.substringBefore("--")))
}

private fun JsonElement?.texts(): List<String> = when (this) {
    is JsonPrimitive -> listOfNotNull(contentOrNull)
    is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    else -> emptyList()
}

/**
 * What a command asks to play, by its kind, its number and the kind of provider it is from: `playlist from spotify, replace`.
 * Null for a command that names nothing to play. No id, name or address of it is kept.
 */
internal fun askedThingOf(command: String, args: JsonObject?): String? = when (command) {
    "player_queues/play_media" -> {
        val uris = args?.get("media").texts().map(::uriOf)
        val kind = uris.map { it.kind }.distinct().singleOrNull() ?: "item"
        val from = uris.map { it.provider }.distinct().sorted().joinToString(" and ") { if (it == LIBRARY) "the library" else it }.ifEmpty { "nowhere" }
        listOfNotNull(
            if (uris.size == 1) "$kind from $from" else "${uris.size} of kind $kind from $from",
            (args?.get("option") as? JsonPrimitive)?.contentOrNull?.let(::codeOf),
            "starting at one of its items".takeIf { args?.containsKey("start_item") == true },
        ).joinToString(", ")
    }
    "player_queues/play_index" -> "an item of the queue"
    "player_queues/resume", "player_queues/play_pause", "players/cmd/play", "players/cmd/play_pause" -> "the queue as it was"
    "player_queues/transfer" -> "the queue of another speaker"
    else -> null
}
