package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.UUID

const val DEV_USERNAME = "demo"
const val DEV_PASSWORD = "demo"
const val DEV_GUEST_USERNAME = "guest"
const val DEV_GUEST_PASSWORD = "guest"
const val DEV_VISITOR_USERNAME = "visitor"
const val DEV_VISITOR_PASSWORD = "visitor"

internal val GUEST_AVATAR_ID = "a7".repeat(32)

private val playerCommands = setOf("players/all", "player_queues/all")
private val playerReads = playerCommands + "player_queues/items"
private val playerSettings = setOf("config/player_queues/save", "config/players/save", "config/players/dsp/save")
private val libraryChanges = setOf("music/playlists/add_playlist_tracks", "player_queues/save_as_playlist") +
    listOf("playlists/create_playlist", "mark_played", "mark_unplayed", "library/add_item", "library/remove_item").map { "music/$it" }

/* The commands that 2.10 refuses for a speaker the user may not see. */
private val limitedCommands = listOf("play_media", "play_index", "play_pause", "pause", "resume", "next", "previous", "seek", "skip").map { "player_queues/$it" } +
    listOf("play_pause", "play", "pause", "volume_set", "volume_mute", "volume_up", "volume_down", "group_volume_up", "group_volume_down", "group_volume_mute").map { "players/cmd/$it" }
private const val GUEST_ROLE = "guest"
private const val USER_ROLE = "user"
private const val ADMIN_ROLE = "admin"

private val readScopes = listOf("config.players.read", "library.read", "players.read", "providers.read", "queues.read")
private val memberScopes = listOf("config.providers.read", "library.write")
private val controlScopes = listOf("players.control", "queues.control")

/* As far as the commands here ask for them. From 2.11 the server's guest role reads players and queues but controls neither. */
private fun roleScopes(is210: Boolean) = mapOf(
    ADMIN_ROLE to listOf("*"),
    USER_ROLE to readScopes + controlScopes + memberScopes,
    GUEST_ROLE to if (is210) readScopes + controlScopes else readScopes,
)

internal fun roleScopesJson(is210: Boolean) = JsonObject(roleScopes(is210).mapValues { (_, scopes) -> JsonArray(scopes.map(::JsonPrimitive)) })

/* `players` is the server's `player_filter`: the speakers the user may see, empty for all. */
internal class DevUser(
    val username: String,
    private val password: String,
    private val displayName: String,
    private val role: String,
    private val avatarId: String? = null,
    private val tokenMark: String = "",
    private val players: List<String> = emptyList(),
    val preferences: JsonObject = JsonObject(emptyMap()),
) {
    val userId = "casaamp-dev-$username"
    val isAdmin get() = role == ADMIN_ROLE
    val isGuest get() = role == GUEST_ROLE

    fun accepts(username: String?, password: String?) = username == this.username && password == this.password

    fun newToken(prefix: String) = prefix + tokenMark + UUID.randomUUID()

    fun owns(token: String, prefix: String) = token.startsWith(prefix + tokenMark)

    fun mayRun(command: String, is210: Boolean): Boolean {
        val scope = when {
            command in playerReads -> return true
            command in playerSettings -> "config.players.write"
            command.startsWith("music/favorites/") || command in libraryChanges -> "library.write"
            command == "config/core/get" -> "config.core.read"
            command == "config/core/save" -> "config.core.write"
            command.startsWith("config/providers/") -> "config.providers.read"
            command.startsWith("players/") -> "players.control"
            command.startsWith("player_queues/") -> "queues.control"
            else -> return true
        }
        return roleScopes(is210).getValue(role).any { it == scope || it == "*" }
    }

    fun sees(playerId: String?) = players.isEmpty() || playerId in players

    fun mayReach(command: String, playerId: String?) = command !in limitedCommands || playerId == null || sees(playerId)

    fun visible(command: String, result: JsonElement?) =
        if (command !in playerCommands || result !is JsonArray) result else JsonArray(result.filter { sees(it.playerId()) })

    private fun JsonElement.playerId() =
        (this as? JsonObject)?.let { it["player_id"] ?: it["queue_id"] }?.let { (it as? JsonPrimitive)?.contentOrNull }

    fun json(serverUrl: String, preferences: JsonObject = this.preferences) = buildJsonObject {
        put("user_id", userId)
        put("username", username)
        put("role", role)
        put("enabled", true)
        put("created_at", "2026-01-01T00:00:00+00:00")
        put("display_name", displayName)
        put("avatar_url", avatarId?.let { "$serverUrl/imageproxy/$it" })
        put("preferences", preferences)
        put("provider_filter", JsonArray(emptyList()))
        putJsonArray("player_filter") { players.forEach { add(JsonPrimitive(it)) } }
    }
}

/* As the web app's Discover page saves it, with ids of its own that are no rows of the server. */
private val guestDiscoverRows = buildJsonObject {
    putJsonArray("hidden") { listOf("top_picks", rowUri("random_artists")).forEach(::add) }
    putJsonArray("shown") { add(rowUri("most_played_tracks")) }
    putJsonArray("order") {
        listOf("players", "top_picks", rowUri("favorite_radio"), rowUri("most_played_tracks"), rowUri("recently_played")).forEach(::add)
    }
}

/* The guest sees only Bedroom and Kitchen, so a switch shows at once: other speakers, other music. The one with
   no token mark comes last, as it owns every other token. */
internal val devUsers = listOf(
    DevUser(
        DEV_GUEST_USERNAME,
        DEV_GUEST_PASSWORD,
        displayName = "Marlo Quist",
        role = USER_ROLE,
        avatarId = GUEST_AVATAR_ID,
        tokenMark = "guest-",
        players = listOf(DevWorld.BEDROOM, DevWorld.KITCHEN),
        preferences = JsonObject(mapOf("theme" to JsonPrimitive("dark"), "discover.rows" to guestDiscoverRows)),
    ),
    DevUser(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD, displayName = "Wren Calloway", role = GUEST_ROLE, tokenMark = "visitor-"),
    DevUser(DEV_USERNAME, DEV_PASSWORD, displayName = "Demo Listener", role = ADMIN_ROLE),
)
