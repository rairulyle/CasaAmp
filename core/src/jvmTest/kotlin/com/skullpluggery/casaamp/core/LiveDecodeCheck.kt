package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val playerTypes = setOf("player", "multi_channel", "stereo_pair", "group", "protocol", "display", "visualizer", "light", "source", "controller", "unknown")
private val playbackStates = setOf("playing", "paused", "idle", "unknown")
private val pathPattern = Regex("""at (?:path|element): (\$[A-Za-z0-9_.\[\]]*)""")

/* Opt-in check against a real server, read-only. Only counts, JSON key paths and values from fixed
   allowlists are written or reported, because server content and identity must never leave the run;
   serialization messages can quote the input, so they are reduced to class, path and missing keys. */
class LiveDecodeCheck {
    private val live = System.getenv("CASAAMP_LIVE") == "1"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val store = SettingsSessionStore(MapSettings())
    private val client = MaClient(KtorSocketFactory(http), scope)
    private val session = MaSession(client, store, "casaamp-decode-check", scope)
    private val properties by lazy { Properties().apply { File("../local.properties").reader().use(::load) } }
    private val url by lazy { properties.getProperty("ma.url") }
    private val username by lazy { properties.getProperty("ma.username") }
    private val password by lazy { properties.getProperty("ma.password") }
    private val outFile = File("../.superpowers/recon/live-decode.txt")
    private val lines = mutableListOf<String>()
    private val skipped = mutableListOf<String>()
    private var stage = "setup"

    @Before
    fun requireLive() = assumeTrue(live)

    @After
    fun tearDown() {
        try {
            if (live) runBlocking { withTimeout(30.seconds) { session.signOut() } }
        } finally {
            scope.cancel()
            http.close()
        }
    }

    @Test
    fun liveRepliesDecodeWithTheAppModels() {
        try {
            runBlocking { withTimeout(3.minutes) { checkAll() } }
        } catch (e: Throwable) {
            throw AssertionError("decode check failed at $stage: ${e::class.simpleName}")
        }
        write()
        if (skipped.isNotEmpty()) throw AssertionError("skipped elements:\n" + skipped.joinToString("\n"))
    }

    private suspend fun checkAll() {
        stage = "sign-in"
        check(session.signIn(url, username, password) == SignInResult.Success)

        stage = "players"
        val players = read("players/all")
        compare<Player>("players/all", players)
        playerCounts(players)

        stage = "queues"
        val queues = read("player_queues/all")
        compare<PlayerQueue>("player_queues/all", queues)

        stage = "queue items"
        decodeList<PlayerQueue>(queues).withIndex().filter { it.value.itemCount > 0 }.forEach { (index, queue) ->
            val args = buildJsonObject {
                put("queue_id", queue.queueId)
                put("limit", 20)
                put("offset", 0)
            }
            compare<QueueItem>("player_queues/items[queue $index]", read("player_queues/items", args))
        }

        stage = "recommendations"
        val folders = read("music/recommendations")
        compare<MediaItem>("music/recommendations", folders)
        (folders as? JsonArray).orEmpty().forEachIndexed { index, folder ->
            compare<MediaItem>("music/recommendations[$index].items", (folder as? JsonObject)?.get("items"))
        }
        compare<MediaItem>("music/recently_played_items", read("music/recently_played_items", limit(10)))

        stage = "library"
        listOf("artists", "albums", "tracks", "playlists", "radios").forEach { type ->
            compare<MediaItem>("music/$type/library_items", read("music/$type/library_items", limit(5)))
        }

        stage = "children"
        childrenOf("albums", "music/albums/album_tracks")
        childrenOf("artists", "music/artists/top_tracks")
        childrenOf("artists", "music/artists/artist_albums")
        childrenOf("playlists", "music/playlists/playlist_tracks")

        stage = "search"
        val search = read(
            "music/search",
            buildJsonObject {
                put("search_query", "a")
                put("limit", 3)
            },
        ) as? JsonObject
        lines += "music/search: ${if (search == null) "not an object" else "object"}"
        search.orEmpty().toSortedMap().forEach { (group, value) ->
            if (value is JsonArray) compare<MediaItem>("music/search.$group", value)
        }

        stage = "sign-out"
        session.signOut()
    }

    private suspend fun read(command: String, args: JsonObject? = null): JsonElement? = try {
        client.call(command, args)
    } catch (e: MaException) {
        lines += "$command: ERROR ${e.errorCode}"
        null
    }

    private fun limit(n: Int) = buildJsonObject { put("limit", n) }

    private suspend fun childrenOf(type: String, command: String) {
        val parents = decodeList<MediaItem>(read("music/$type/library_items", limit(5)))
        parents.forEachIndexed { index, parent ->
            val args = buildJsonObject {
                put("item_id", parent.itemId)
                put("provider_instance_id_or_domain", parent.provider)
            }
            compare<MediaItem>("$command[$type $index]", read(command, args))
        }
    }

    private inline fun <reified T> compare(label: String, element: JsonElement?) {
        val array = element as? JsonArray
        if (array == null) {
            lines += "$label: not an array"
            return
        }
        val decoded = decodeList<T>(array).size
        lines += "$label: raw ${array.size}, decoded $decoded"
        if (decoded == array.size) return
        val serializer = serializer<T>()
        array.forEachIndexed { index, item ->
            reasonFor(serializer, item)?.let { skipped += "$label[$index]: $it" }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun <T> reasonFor(serializer: KSerializer<T>, item: JsonElement): String? = try {
        maJson.decodeFromJsonElement(serializer, item)
        null
    } catch (e: MissingFieldException) {
        "${e::class.simpleName} missing ${e.missingFields.sorted()}"
    } catch (e: Exception) {
        val message = e.message.orEmpty()
        val path = pathPattern.find(message)?.groupValues?.get(1)?.replace(Regex("""\[\d+]"""), "[i]") ?: "(no path)"
        val kind = when {
            "Failed to parse" in message -> "parse-failure"
            "Expected" in message -> "wrong-json-kind"
            else -> "other"
        }
        "${e::class.simpleName} $kind at $path"
    }

    private fun playerCounts(element: JsonElement?) {
        val raw = (element as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val decoded = decodeList<Player>(element)
        lines += "players raw total: ${raw.size}"
        listOf("enabled", "available", "hide_in_ui", "private").forEach { key ->
            val values = raw.map { (it[key] as? JsonPrimitive)?.booleanOrNull }
            lines += "players raw $key: true ${values.count { it == true }}, false ${values.count { it == false }}, " +
                "absent-or-other ${values.count { it == null }}"
        }
        lines += "players raw by type: " + bucket(raw, "type", playerTypes)
        lines += "players raw by playback_state: " + bucket(raw, "playback_state", playbackStates)
        val listed = decoded.filter { it.enabled && it.type != "protocol" && !it.hideInUi && !it.private }
        lines += "players decoded: ${decoded.size}"
        lines += "players listed (enabled, type not protocol, not hide_in_ui, not private): ${listed.size}"
        lines += "players listed and available: ${listed.count { it.available }}"
    }

    private fun bucket(raw: List<JsonObject>, key: String, allowed: Set<String>) =
        raw.groupingBy { obj ->
            when (val value = obj[key]) {
                null -> "(absent)"
                is JsonPrimitive -> value.contentOrNull?.takeIf { it in allowed } ?: "(other)"
                else -> "(non-string)"
            }
        }.eachCount().toSortedMap().entries.joinToString(", ") { (k, v) -> "$k $v" }

    private fun write() {
        val text = (lines + listOf("skipped elements: ${skipped.size}") + skipped).joinToString("\n", postfix = "\n")
        val lower = text.lowercase()
        val host = url.substringAfter("://").takeWhile { it !in "/?#:" }.lowercase()
        check(host !in lower && username.lowercase() !in lower) { "privacy check failed" }
        outFile.parentFile.mkdirs()
        outFile.writeText(text)
    }

    private fun JsonObject?.orEmpty(): Map<String, JsonElement> = this ?: emptyMap()
}
