package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.server.ServerAddress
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.io.File
import java.util.Properties
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val VALUE_CAP = 25
private val valueKeys = setOf(
    "type", "state", "playback_state", "media_type", "repeat_mode", "content_type", "codec_type",
    "supported_features", "image_type", "album_type", "provider_domain", "event",
)
private val numberValueKeys = setOf("sample_rate", "bit_depth", "channels")
private val locatorKeys = setOf("path", "image_url", "url", "uri")
private val schemePattern = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://")

private class ObjectShape {
    var seen = 0
    val fields = sortedMapOf<String, Shape>()
    val present = mutableMapOf<String, Int>()
}

private class ArrayShape {
    val element = Shape()
    val lengths = sortedSetOf<String>()
}

private class Shape {
    var isNull = false
    var bool = false
    var string = false
    var int = false
    var float = false
    var overflow = false
    val values = sortedSetOf<String>()
    val locators = sortedSetOf<String>()
    var obj: ObjectShape? = null
    var arr: ArrayShape? = null
    val isEmpty get() = !isNull && !bool && !string && !int && !float && locators.isEmpty() && obj == null && arr == null

    fun add(element: JsonElement?, key: String?, classify: (String) -> String) {
        when (element) {
            null, JsonNull -> isNull = true
            is JsonPrimitive -> addPrimitive(element, key, classify)
            is JsonObject -> {
                val o = obj ?: ObjectShape().also { obj = it }
                o.seen++
                element.forEach { (k, v) ->
                    o.fields.getOrPut(k, ::Shape).add(v, k, classify)
                    o.present[k] = (o.present[k] ?: 0) + 1
                }
            }
            is JsonArray -> {
                val a = arr ?: ArrayShape().also { arr = it }
                a.lengths += when {
                    element.isEmpty() -> "0"
                    element.size <= 10 -> "1-10"
                    else -> "10+"
                }
                element.forEach { a.element.add(it, key, classify) }
            }
        }
    }

    private fun addPrimitive(p: JsonPrimitive, key: String?, classify: (String) -> String) {
        when {
            p.isString && key in locatorKeys -> locators += classify(p.content)
            p.isString -> {
                string = true
                if (key in valueKeys) remember(p.content)
            }
            p.booleanOrNull != null -> bool = true
            else -> {
                if (p.content.any { it in ".eE" }) float = true else int = true
                if (key in numberValueKeys) remember(p.content)
            }
        }
    }

    private fun remember(value: String) {
        if (value in values || values.size < VALUE_CAP) values += value else overflow = true
    }

    fun parts(absent: Boolean): List<String> {
        val listed = if (values.isEmpty()) "" else values.joinToString(", ", " {", if (overflow) ", ...}" else "}")
        val number = when {
            int && float -> "number"
            int -> "int"
            float -> "float"
            else -> null
        }
        return listOfNotNull(
            obj?.let { "object" },
            arr?.let { a -> "array(len ${a.lengths.joinToString("/")})" },
            if (string) "string" + if (number == null) listed else "" else null,
            locators.takeIf { it.isNotEmpty() }?.joinToString(", ", "string<", ">"),
            number?.let { it + if (string) "" else listed },
            "boolean".takeIf { bool },
            "null".takeIf { isNull },
            "absent".takeIf { absent },
        )
    }

    fun render(name: String, indent: Int, out: MutableList<String>, absent: Boolean = false) {
        out += "  ".repeat(indent) + "$name: " + parts(absent).joinToString(" | ").ifEmpty { "(no samples)" }
        obj?.let { o -> o.fields.forEach { (k, child) -> child.render(k, indent + 1, out, (o.present[k] ?: 0) < o.seen) } }
        arr?.element?.takeUnless { it.isEmpty }?.render("[]", indent + 1, out)
    }
}

/* Opt-in recon against a real server. Every command sent is a pure read; replies are reduced to
   key and type shapes before anything touches disk, and each file is checked for the entered host
   and username so library content and server identity never leave the run. */
class LiveShapeProbe {
    private val live = System.getenv("CASAAMP_LIVE") == "1"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val store = SettingsSessionStore(MapSettings())
    private val client = MaClient(KtorSocketFactory(http), scope)
    private val session = MaSession(client, store, "casaamp-shape-probe", scope)
    private val properties by lazy { Properties().apply { File("../local.properties").reader().use(::load) } }
    private val url by lazy { properties.getProperty("ma.url") }
    private val username by lazy { properties.getProperty("ma.username") }
    private val password by lazy { properties.getProperty("ma.password") }
    private val address by lazy { ServerAddress.parse(url)!! }
    private val host by lazy { hostOf(address.baseUrl) }
    private val outDir = File("../.superpowers/recon/shapes")
    private val commands = mutableListOf<String>()
    private val events = ConcurrentLinkedQueue<Incoming.Event>()
    private var serverBaseHost: String? = null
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
    fun recordsReplyShapes() = runBlocking {
        try {
            withTimeout(5.minutes) { probeAll() }
        } catch (e: Throwable) {
            throw AssertionError("probe failed at $stage: ${e::class.simpleName}")
        }
    }

    /* Runs apart from recordsReplyShapes so a home-row check sends only sign-in, the two
       recommendation reads and the two queue reads, and keeps the other recorded files. */
    @Test
    fun recordsHomeRowAndQueueItemShapes() = runBlocking {
        try {
            withTimeout(5.minutes) { probeHomeAndQueues() }
        } catch (e: Throwable) {
            throw AssertionError("probe failed at $stage: ${e::class.simpleName}")
        }
    }

    private suspend fun probeHomeAndQueues() {
        outDir.mkdirs()
        stage = "sign-in"
        check(session.signIn(url, username, password) == SignInResult.Success)

        stage = "recommendation-items"
        val rows = (client.call("music/recommendations") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .filter { (it["enabled_by_default"] as? JsonPrimitive)?.booleanOrNull != false }
            .take(12)
        write("14-recommendation-items.txt", "music/recommendations/items\n" + rows.map { rowShape(it) }.joinToString("\n"))

        stage = "queue-items"
        val queues = (client.call("player_queues/all") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .withIndex()
            .filter { ((it.value["items"] as? JsonPrimitive)?.intOrNull ?: 0) > 0 }
            .take(3)
        val queueText = if (queues.isEmpty()) {
            "SKIPPED: no queue has items\n"
        } else {
            queues.map { (index, queue) ->
                val args = buildJsonObject {
                    put("queue_id", queue.str("queue_id"))
                    put("limit", 10)
                }
                "queue $index\n" + (readOrError("player_queues/items", args).fold({ shapeText(it) }, { "${it.message}\n" }))
            }.joinToString("\n")
        }
        write("15-queue-items.txt", "player_queues/items (limit=10)\n$queueText")

        stage = "sign-out"
        session.signOut()
    }

    private suspend fun rowShape(row: JsonObject): String {
        val provider = row.str("provider")
        val label = if (provider == "recommendations") row.str("item_id") else "provider-row"
        val header = "row $label (type: ${row.str("type")})\n"
        val args = buildJsonObject {
            put("provider", provider)
            put("item_id", row.str("item_id"))
        }
        return header + readOrError("music/recommendations/items", args).fold(
            { result ->
                val items = (result as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                val mediaTypes = items.mapNotNull { it.str("media_type") }.toSortedSet()
                listOf(
                    "  media_types: ${mediaTypes.joinToString(", ", "{", "}")}",
                    "  artists array: " + tally(items) { it["artists"] is JsonArray },
                    "  album object: " + tally(items) { it["album"] is JsonObject },
                    "  top-level image: " + tally(items) { it["image"] is JsonObject },
                    "  metadata.images: " + tally(items) { (it["metadata"] as? JsonObject)?.get("images") is JsonArray },
                    "  provider_mappings: " + tally(items) { it["provider_mappings"] is JsonArray },
                ).joinToString("\n", postfix = "\n") + shapeText(result)
            },
            { "${it.message}\n" },
        )
    }

    private fun tally(items: List<JsonObject>, test: (JsonObject) -> Boolean): String {
        val hits = items.count(test)
        return when (hits) {
            0 -> if (items.isEmpty()) "n/a (no items)" else "no"
            items.size -> "yes"
            else -> "mixed ($hits of ${items.size})"
        }
    }

    private suspend fun readOrError(command: String, args: JsonObject): Result<JsonElement?> = try {
        Result.success(client.call(command, args))
    } catch (e: MaException) {
        Result.failure(IllegalStateException("ERROR ${e.errorCode}"))
    } catch (_: NotConnectedException) {
        Result.failure(IllegalStateException("ERROR not-connected"))
    }

    private suspend fun probeAll() {
        outDir.mkdirs()
        outDir.listFiles()?.forEach { it.delete() }

        stage = "hello"
        val hello = KtorSocketFactory(http).open(address.wsUrl).let { socket ->
            try {
                withTimeout(10.seconds) { socket.incoming.first() }
            } finally {
                runCatching { socket.close() }
            }
        }
        val helloJson = maJson.parseToJsonElement(hello)
        serverBaseHost = ((helloJson as? JsonObject)?.get("base_url") as? JsonPrimitive)?.contentOrNull?.let(::hostOf)
        commands += "| 12-hello.txt | (first frame after connect, nothing sent) | |"
        write("12-hello.txt", "hello\n" + shapeText(helloJson))

        stage = "sign-in"
        check(session.signIn(url, username, password) == SignInResult.Success)
        scope.launch { client.events.collect { events += it } }

        stage = "players"
        probe("01-players-all.txt", "players/all")

        stage = "queues"
        val queues = probe("02-player-queues-all.txt", "player_queues/all") as? JsonArray
        val queueId = queues.orEmpty().filterIsInstance<JsonObject>()
            .firstOrNull { ((it["items"] as? JsonPrimitive)?.intOrNull ?: 0) > 0 }
            ?.let { it.str("queue_id") }
        if (queueId == null) {
            skip("03-player-queues-items.txt", "player_queues/items", "no queue has items")
        } else {
            probe(
                "03-player-queues-items.txt", "player_queues/items", "queue_id, limit=10",
                buildJsonObject {
                    put("queue_id", queueId)
                    put("limit", 10)
                },
            )
        }

        stage = "recommendations"
        probe("04-recommendations.txt", "music/recommendations")
        probe("05-recently-played.txt", "music/recently_played_items", "limit=10", buildJsonObject { put("limit", 10) })

        stage = "library"
        val library = listOf("artists", "albums", "tracks", "playlists", "radios").associateWith { type ->
            probe("06-library-$type.txt", "music/$type/library_items", "limit=5", buildJsonObject { put("limit", 5) })
        }

        stage = "search"
        probe(
            "07-search.txt", "music/search", "search_query=\"a\", limit=3",
            buildJsonObject {
                put("search_query", "a")
                put("limit", 3)
            },
        )

        stage = "album"
        val album = first(library["albums"])
        if (album == null) {
            skip("08-album-tracks.txt", "music/albums/album_tracks", "no library album")
            skip("08-album-get.txt", "music/albums/get", "no library album")
        } else {
            probe("08-album-tracks.txt", "music/albums/album_tracks", REF_ARGS, ref(album))
            probe("08-album-get.txt", "music/albums/get", "$REF_ARGS, allow_update_metadata=false", ref(album, noUpdate = true))
        }

        stage = "artist"
        val artist = first(library["artists"])
        if (artist == null) {
            skip("09-artist-albums.txt", "music/artists/artist_albums", "no library artist")
            skip("09-artist-tracks.txt", "music/artists/artist_tracks", "no library artist")
        } else {
            probe("09-artist-albums.txt", "music/artists/artist_albums", "$REF_ARGS, limit=10", ref(artist, limit = 10))
            probe("09-artist-tracks.txt", "music/artists/artist_tracks", "$REF_ARGS, limit=10", ref(artist, limit = 10))
        }

        stage = "playlist"
        val playlist = first(library["playlists"])
        if (playlist == null) {
            skip("10-playlist-tracks.txt", "music/playlists/playlist_tracks", "no library playlist")
        } else {
            probe("10-playlist-tracks.txt", "music/playlists/playlist_tracks", "$REF_ARGS, limit=10", ref(playlist, limit = 10))
        }

        stage = "lyrics"
        probeLyrics((library["tracks"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>())

        stage = "events"
        delay(15.seconds)
        writeEvents()

        stage = "commands"
        write(
            "_commands.md",
            (listOf("# Probed commands", "", "| file | command | args sent |", "| --- | --- | --- |") + commands)
                .joinToString("\n", postfix = "\n"),
        )
        stage = "sign-out"
        session.signOut()
    }

    /* metadata/get_track_lyrics refreshes a library track's metadata when it has no stored LRC
       lyrics, which writes to the library, so it is only sent for a track that already has them. */
    private suspend fun probeLyrics(tracks: List<JsonObject>) {
        val full = tracks.mapIndexed { index, track ->
            val file = if (index == 0) "11-track-get.txt" else null
            val reply = if (file != null) {
                probe(file, "music/tracks/get", "$REF_ARGS, allow_update_metadata=false", ref(track, noUpdate = true))
            } else {
                runCatching { client.call("music/tracks/get", ref(track, noUpdate = true)) }.getOrNull()
            }
            reply as? JsonObject
        }
        val withLyrics = full.filterNotNull().firstOrNull { track ->
            ((track["metadata"] as? JsonObject)?.get("lrc_lyrics") as? JsonPrimitive)?.contentOrNull != null
        }
        if (withLyrics == null) {
            skip("11-track-lyrics.txt", "metadata/get_track_lyrics", "no probed library track has stored lrc_lyrics")
        } else {
            probe("11-track-lyrics.txt", "metadata/get_track_lyrics", "track (full track object)", buildJsonObject { put("track", withLyrics) })
        }
    }

    private suspend fun probe(file: String, command: String, argSummary: String = "", args: JsonObject? = null): JsonElement? {
        commands += "| $file | `$command` | $argSummary |"
        val result = try {
            client.call(command, args)
        } catch (e: MaException) {
            write(file, "$command\nERROR ${e.errorCode}\n")
            return null
        } catch (_: NotConnectedException) {
            write(file, "$command\nERROR not-connected\n")
            return null
        }
        write(file, "$command\n" + shapeText(result))
        return result
    }

    private fun skip(file: String, command: String, reason: String) {
        commands += "| $file | `$command` | not sent: $reason |"
        write(file, "$command\nSKIPPED: $reason\n")
    }

    private fun writeEvents() {
        val byName = events.groupBy { it.event }.toSortedMap()
        val text = if (byName.isEmpty()) {
            "no events arrived\n"
        } else {
            byName.entries.joinToString("\n") { (name, samples) ->
                val withId = samples.count { it.objectId != null }
                val objectId = when (withId) {
                    0 -> "absent"
                    samples.size -> "present"
                    else -> "present | absent"
                }
                val data = Shape().apply { samples.forEach { add(it.data, null, ::classify) } }
                val lines = mutableListOf("event $name (${samples.size} samples, object_id: $objectId)")
                data.render("data", 1, lines)
                lines.joinToString("\n", postfix = "\n")
            }
        }
        commands += "| 13-events.txt | (listened about 15 s after sign-in, nothing sent) | |"
        write("13-events.txt", text)
    }

    private fun shapeText(element: JsonElement?): String {
        val lines = mutableListOf<String>()
        Shape().apply { add(element, null, ::classify) }.render("result", 0, lines)
        return lines.joinToString("\n", postfix = "\n")
    }

    private fun classify(value: String): String {
        val scheme = schemePattern.find(value)?.groupValues?.get(1)?.lowercase()
        return when (scheme) {
            null -> "relative-or-id"
            "http", "https" -> when (hostOf(value)) {
                host -> "absolute-url(same-host-as-entered)"
                serverBaseHost -> "absolute-url(other-host, matches-hello-base_url)"
                else -> "absolute-url(other-host)"
            }
            "library" -> "uri-scheme-form(library)"
            else -> "uri-scheme-form(other)"
        }
    }

    private fun write(file: String, text: String) {
        val lower = text.lowercase()
        check(host.lowercase() !in lower && username.lowercase() !in lower) { "privacy check failed" }
        File(outDir, file).writeText(text)
    }

    private fun first(result: JsonElement?) = (result as? JsonArray)?.firstOrNull() as? JsonObject

    private fun ref(item: JsonObject, limit: Int? = null, noUpdate: Boolean = false) = buildJsonObject {
        put("item_id", item.str("item_id"))
        put("provider_instance_id_or_domain", item.str("provider"))
        limit?.let { put("limit", it) }
        if (noUpdate) put("allow_update_metadata", false)
    }

    private fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val REF_ARGS = "item_id, provider_instance_id_or_domain"

        fun hostOf(url: String) =
            url.substringAfter("://").takeWhile { it !in "/?#" }.substringAfterLast('@').substringBeforeLast(':').lowercase()
    }
}
