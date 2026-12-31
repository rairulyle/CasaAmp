package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.dev.DevServer
import com.skullpluggery.casaamp.core.library.HomeLayout
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.RowItems
import com.skullpluggery.casaamp.core.library.homeLayoutOf
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val LIBRARY_ROWS_PROVIDER = "recommendations"
private const val FULL_ROW_LIMIT = 25
private const val READS_AT_ONCE = 4
private val readTimeout = 45.seconds
private val longNumber = Regex("\\d{4,}")
private val address = Regex("\\S*(://|@)\\S*")
private val seededTitle = Regex("(?i)\\b(because you[^:]*? (?:to|played|like|liked|love|loved|follow)|similar to|more like|more from|inspired by|based on|fans of|if you like)\\b.+")
private val seededId = Regex("(?i)(because_you_[a-z]+(?:_to)?|similar_to|more_like|inspired_by|based_on|fans_of)_.+")
private val accountName = Regex("\\s*\\([^)]*\\)\\s*$")

private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private fun objects(reply: JsonElement?) = (reply as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun typesOf(items: List<JsonObject>) =
    items.groupingBy { it.text("media_type") ?: "none" }.eachCount().toSortedMap().entries.joinToString(" ") { (type, count) -> "$type:$count" }.ifEmpty { "-" }

/* Only commands that read. What it writes has row titles, kinds and counts: never an item's name, an address or an account. */
private class HomeRowsReport(private val client: MaClient) {
    private val library = LibraryRepository(client)
    private val statistics = StatisticsRepository(client, library, timeZone = { "UTC" })
    private val slots = Semaphore(READS_AT_ONCE)
    private var domains = emptyMap<String, String>()

    private class Reply(val items: List<JsonObject>, val error: String?) {
        val summary get() = error ?: "${items.size} (${typesOf(items)})"
    }

    private suspend fun read(command: String, args: JsonObject? = null): Reply = slots.withPermit {
        try {
            Reply(objects(client.call(command, args, timeout = readTimeout)), error = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: MaException) {
            Reply(emptyList(), "error ${e.errorCode}")
        } catch (e: Exception) {
            Reply(emptyList(), "error ${e::class.simpleName}")
        }
    }

    private fun domainOf(provider: String) = domains[provider] ?: provider.substringBefore("--")

    private fun idOf(row: JsonObject) = row.text("item_id").orEmpty().replace(longNumber, "#").replace(address, "[id]").replace(seededId, "$1_[…]")

    /* Some services put their account, or an artist they start from, in a row's title. */
    private fun titleOf(row: JsonObject): String {
        val title = row.text("name").orEmpty().replace(address, "[address]")
        if (row.text("provider") == LIBRARY_ROWS_PROVIDER) return title
        return title.replace(accountName, " (…)").replace(seededTitle) { "${it.groupValues[1]} […]" }
    }

    private fun uriOf(row: JsonObject) = row.text("uri").orEmpty().ifEmpty { "${row.text("provider")}://folder/${row.text("item_id")}" }

    suspend fun lines(): List<String> = coroutineScope {
        val server = (client.state.value as ConnectionState.Connected).server
        val providers = objects(client.call("providers"))
        domains = providers.mapNotNull { p -> p.text("instance_id")?.let { it to (p.text("domain") ?: "?") } }.toMap()
        val offering = providers.filter { p -> (p["supported_features"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.contentOrNull == "recommendations" } }

        val user = client.call("auth/me") as? JsonObject
        val layout = homeLayoutOf(user)
        val rows = objects(client.call("music/recommendations", timeout = readTimeout))
        val byUri = rows.associateBy(::uriOf)
        val kept = HomeRows(client).read()
        val counts = rows.map { row -> async { rowLine(row, layout, kept.indexOfFirst { it.itemId == row.text("item_id") && it.provider == row.text("provider") }) } }.awaitAll()

        val sources = listOf(
            "music/in_progress_items" to null,
            "music/recently_played_items" to buildJsonObject { put("limit", 12) },
            "music/recently_added_tracks" to null,
            "music/genres/library_items" to buildJsonObject {
                put("hide_empty", true)
                put("limit", 50)
            },
            "music/browse" to null,
            "music/browse" to buildJsonObject { put("path", "discover://") },
        ).map { (command, args) -> async { "$command${args?.let { " $it" }.orEmpty()}: ${read(command, args).summary}" } }.awaitAll()
        val topArtists = runCatching { "${statistics.homeArtists().size}" }.getOrElse { "error ${it::class.simpleName}" }

        listOf(
            "server ${server.serverVersion}, schema ${server.schemaVersion}",
            "providers offering rows: " + offering.groupingBy { it.text("domain") ?: "?" }.eachCount().entries.joinToString { (domain, count) -> "$domain x$count" },
            "rows listed: ${rows.size}, on by default: ${rows.count(::isOnByDefault)}, listed on CasaAmp's Home: ${kept.size}",
            "",
            "SAVED LAYOUT (read by CasaAmp and the web app)",
            "keys: " + (user?.get("preferences") as? JsonObject).orEmpty().keys.filter { it.startsWith("discover") }.ifEmpty { listOf("none") }.joinToString(),
            "hidden: " + named(layout.hidden, byUri),
            "turned on: " + named(layout.shown, byUri),
            "order: " + named(layout.order, byUri),
            "",
            "ROWS, in the server's order: id | title | subtitle | provider | default | kind | items (types) | all | CasaAmp",
        ) + counts + listOf("", "OTHER READS") + sources + "Home's top artists shelf (statistics/listening_time, 30 days): $topArtists"
    }

    private fun isOnByDefault(row: JsonObject) = (row["enabled_by_default"] as? JsonPrimitive)?.booleanOrNull != false

    private fun named(uris: List<String>, rows: Map<String, JsonObject>) = uris.joinToString { uri ->
        rows[uri]?.let { "${domainOf(it.text("provider").orEmpty())}/${idOf(it)}" } ?: uri.takeIf { "://" !in it } ?: "[row not listed now]"
    }.ifEmpty { "-" }

    private suspend fun rowLine(row: JsonObject, layout: HomeLayout, place: Int): String {
        val provider = row.text("provider").orEmpty()
        val args = buildJsonObject {
            put("provider", provider)
            put("item_id", row.text("item_id"))
        }
        val raw = read("music/recommendations/items", args)
        val all = read(
            "music/browse",
            buildJsonObject {
                put("path", "discover://$provider/${row.text("item_id")}")
                put("limit", FULL_ROW_LIMIT)
            },
        )
        val rest = all.items.filterNot { it.text("name") == ".." }
        val more = all.error ?: if (rest.isEmpty()) "none" else "${rest.size}${if (all.items.size >= FULL_ROW_LIMIT) "+" else ""}"
        return listOf(
            idOf(row),
            titleOf(row),
            if (row.text("subtitle").isNullOrEmpty()) "no subtitle" else "subtitle",
            domainOf(provider),
            if (isOnByDefault(row)) "on" else "off",
            row.text("type") ?: "-",
            raw.summary,
            more,
            verdict(row, layout, place, raw),
        ).joinToString(" | ")
    }

    private suspend fun verdict(row: JsonObject, layout: HomeLayout, place: Int, raw: Reply): String {
        if (uriOf(row) in layout.hidden) return "DROPPED: hidden in the saved layout"
        if (place < 0) return if (isOnByDefault(row)) "DROPPED: could not be read" else "DROPPED: off by default and not turned on"
        val shown: RowItems = try {
            slots.withPermit { library.rowItems(HomeRows(client).read()[place]) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "DROPPED: its items failed (${e::class.simpleName})"
        }
        val title = if (shown.hasMore) ", title opens the rest" else ""
        val lost = raw.items.filterNot { item -> shown.items.any { it.uri == item.text("uri") } }
        return when {
            raw.items.isEmpty() -> "DROPPED: no items"
            shown.items.isEmpty() -> "DROPPED: no item of a kind Home shows (${typesOf(raw.items)})"
            shown.items.size < raw.items.size -> "CHANGED at ${place + 1}: ${shown.items.size} of ${raw.items.size}, without ${typesOf(lost)}$title"
            else -> "KEPT at ${place + 1}$title"
        }
    }
}

/* Opt-in: how the real server's home rows compare with what CasaAmp's Home makes of them. */
class LiveHomeRowsProbe : LiveServerTest("casaamp-home-rows-probe") {
    @Test
    fun comparesHomeRows() = runBlocking {
        withTimeout(10.minutes) {
            assertEquals(SignInResult.Success, step("sign-in") { session.signIn(url, username, password) })
            val text = step("read") { HomeRowsReport(client).lines() }.joinToString("\n", postfix = "\n") { line ->
                listOf(host, username).filter { it.isNotBlank() }.fold(line) { clean, secret -> clean.replace(secret, "[private]", ignoreCase = true) }
            }
            requirePrivate(text)
            File("../.superpowers/recon/home-rows.txt").apply { parentFile.mkdirs() }.writeText(text)
            println(text)
            step("sign-out") { session.signOut() }
        }
    }
}

class HomeRowsReportTest {
    @Test
    fun reportsTheRowsOfTheDevServer() = listOf("2.10.16", "2.11.1").forEach { version ->
        val lines = report(version)
        val text = lines.joinToString("\n")
        assertContains(text, "server $version")
        assertEquals("DROPPED: off by default and not turned on", lines.single { it.startsWith("most_played_tracks |") }.substringAfterLast(" | "))
        assertContains(lines.single { it.startsWith("recently_played |") }, "KEPT at 1")
        listOf("127.0.0.1", "Hollin Vey", "Hollow Gardens", "Demo Listener").forEach { assertFalse(it in text, "$it is in the report") }
    }

    private fun report(version: String): List<String> = runBlocking {
        val server = DevServer(0, serverVersion = version).apply { start() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val http = HttpClient(OkHttp) { install(WebSockets) }
        try {
            withTimeout(1.minutes) {
                val client = MaClient(KtorSocketFactory(http), scope)
                val session = MaSession(client, SettingsSessionStore(MapSettings()), "casaamp-test", scope)
                assertEquals(SignInResult.Success, session.signIn("http://127.0.0.1:${server.boundPort}", "demo", "demo"))
                HomeRowsReport(client).lines().also { session.signOut() }
            }
        } finally {
            scope.cancel()
            http.close()
            server.stop()
        }
    }
}
