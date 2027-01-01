package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PLAYED = "recommendations://recently_played"
private const val FORGOTTEN = "recommendations://forgotten_albums"
private const val MADE = "spotify--abc://made_for_you"

@OptIn(ExperimentalCoroutinesApi::class)
class HomeRowsTest {
    private val server = FakeMaServer()
    private var account = "one"
    private var preferences = json("""{"theme":"dark","search.recent":["onion",null,1.50],"discover.genres":{"a":[]}}""")
    private val written = mutableListOf<JsonObject>()

    private fun json(text: String) = maJson.parseToJsonElement(text).jsonObject

    private fun user() = buildJsonObject {
        put("user_id", "u")
        put("username", "dev")
        put("preferences", preferences)
    }

    private suspend fun TestScope.homeRows(): HomeRows {
        server.on("music/recommendations") { Reply.Ok(maJson.parseToJsonElement(Fixtures.RECOMMENDATIONS)) }
        server.on("auth/me") { Reply.Ok(user()) }
        server.on("auth/user/update") { args ->
            assertEquals(JsonPrimitive("u"), args!!["user_id"])
            assertEquals(setOf("user_id", "preferences"), args.keys)
            preferences = args.getValue("preferences").jsonObject
            written += preferences
            Reply.Ok(user())
        }
        val client = signedIn(server).client
        runCurrent()
        return HomeRows(client, { account }, StandardTestDispatcher(testScheduler))
    }

    private fun HomeRows.names() = suspend { choices.first().filter { it.shown }.map { it.row.name } }

    private fun saved(hidden: String = "", shown: String = "", order: String = "") = json("""{"hidden":[$hidden],"shown":[$shown],"order":[$order]}""")

    private fun quoted(vararg ids: String) = ids.joinToString(",") { "\"$it\"" }

    @Test fun rowsThatAreOffByDefaultAreLeftOut() = runTest {
        assertEquals(
            listOf(
                HomeRow("recently_played", "recommendations", "Recently played", null, PLAYED),
                HomeRow("made_for_you", "spotify--abc", "Made for you", "Mixes picked for you", MADE),
            ),
            homeRows().read(),
        )
        assertTrue(written.isEmpty())
    }

    @Test fun aRowTheServerListsTwiceIsThereOnce() = runTest {
        fun row(id: String, name: String, uri: String) = """{"item_id":"$id","provider":"recommendations","name":"$name","uri":"$uri"}"""
        val rows = homeRows()
        val listed = listOf(row("a", "First", "recommendations://a"), row("a", "Same place", ""), row("b", "Second", "recommendations://b"), row("c", "Same uri", "recommendations://b"))
        server.on("music/recommendations") { Reply.Ok(maJson.parseToJsonElement(listed.joinToString(",", "[", "]"))) }
        assertEquals(listOf("First", "Second"), rows.read().map { it.name })
        assertEquals(listOf("First", "Second"), rows.names()())
        rows.show("recommendations://a", false)
        assertEquals(listOf("Second"), rows.names()())
    }

    @Test fun theUsersDiscoverLayoutIsFollowed() = runTest {
        preferences = JsonObject(mapOf("discover.rows" to saved(quoted(PLAYED), quoted(FORGOTTEN), quoted("top_picks", MADE, FORGOTTEN))))
        assertEquals(listOf("made_for_you", "forgotten_albums"), homeRows().read().map { it.itemId })
    }

    @Test fun aLayoutThatCannotBeReadAgainStandsForItsUserOnly() = runTest {
        preferences = JsonObject(mapOf("discover.rows" to saved(hidden = quoted(PLAYED))))
        val rows = homeRows()
        assertEquals(listOf("made_for_you"), rows.read().map { it.itemId })
        server.on("auth/me") { Reply.Fail(999, "busy") }
        assertEquals(listOf("made_for_you"), rows.read().map { it.itemId })
        account = "two"
        assertEquals(2, rows.read().size)
    }

    @Test fun theLayoutOfAnOlderWebAppCounts() = runTest {
        preferences = json(
            """{"discoverRowSettings":{"$PLAYED":{"position":4,"enabled":true},"$MADE":{"position":1,"enabled":true},""" +
                """"recommendations://gone":{"position":0,"enabled":false},"bad":7},"discoverTopPicksEnabled":false}""",
        )
        val rows = homeRows()
        assertEquals(listOf("made_for_you", "recently_played"), rows.read().map { it.itemId })
        assertTrue(rows.show(FORGOTTEN, true))
        assertEquals(
            saved(quoted("top_picks", "recommendations://gone"), quoted(FORGOTTEN), quoted("players", "top_picks", "recommendations://gone", MADE, PLAYED, "genres")),
            written.single()["discover.rows"],
            "the web app reads the older keys no more once this one is there",
        )
        assertTrue("discoverRowSettings" in written.single())
    }

    @Test fun anUnreadableLayoutLeavesHomeAsItIs() = runTest {
        preferences = json("""{"discover.rows":{"hidden":"all","order":[{}]}}""")
        assertEquals(listOf("recently_played", "made_for_you"), homeRows().read().map { it.itemId })
    }

    @Test fun aRowIsTurnedOnAsTheWebAppDoesAndNothingElseChanges() = runTest {
        val before = preferences
        val rows = homeRows()
        rows.read()
        assertTrue(rows.show(FORGOTTEN, true))
        assertEquals(JsonObject(before + ("discover.rows" to saved(shown = quoted(FORGOTTEN)))), written.single())
        assertEquals(listOf("Recently played", "Forgotten albums", "Made for you"), rows.names()())
        assertTrue(rows.show(FORGOTTEN, false))
        assertEquals(saved(hidden = quoted(FORGOTTEN)), written.last()["discover.rows"])
    }

    @Test fun rowsChangePlacesAndThoseThatAreNotListedKeepTheirs() = runTest {
        preferences = JsonObject(mapOf("discover.rows" to saved(order = quoted("players", PLAYED, "tidal://gone", MADE, "genres"))))
        val rows = homeRows()
        rows.read()
        assertTrue(rows.reorder(listOf(MADE, PLAYED)))
        assertEquals(saved(order = quoted("players", MADE, FORGOTTEN, "tidal://gone", PLAYED, "genres")), written.single()["discover.rows"])
        assertEquals(listOf("Made for you", "Recently played"), rows.names()())
    }

    @Test fun aChangeIsMadeOnWhatTheServerHasByThen() = runTest {
        val rows = homeRows()
        rows.read()
        preferences = JsonObject(preferences + mapOf("theme" to JsonPrimitive("light"), "discover.rows" to saved(hidden = quoted(MADE))))
        assertTrue(rows.show(FORGOTTEN, true))
        assertEquals(JsonPrimitive("light"), preferences["theme"])
        assertEquals(saved(quoted(MADE), quoted(FORGOTTEN)), preferences["discover.rows"])
        assertEquals(listOf("Recently played", "Forgotten albums"), rows.names()())
    }

    @Test fun nothingIsWrittenWhenThePreferencesCannotBeRead() = runTest {
        val rows = homeRows()
        rows.read()
        listOf(Reply.Fail(999, "busy"), Reply.Ok(null), Reply.Ok(json("""{"user_id":"u"}""")), Reply.Ok(json("""{"preferences":{}}"""))).forEach { reply ->
            server.on("auth/me") { reply }
            assertFalse(rows.show(FORGOTTEN, true))
            assertEquals(listOf("Recently played", "Made for you"), rows.names()())
        }
        assertTrue(written.isEmpty())
    }

    @Test fun aChangeShowsAtOnceAndGoesBackWhenItIsRefused() = runTest {
        val rows = homeRows()
        rows.read()
        val told = mutableListOf<List<String>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { rows.edited.collect { told += it.map { row -> row.itemId } } }
        server.on("auth/user/update") {
            assertEquals(listOf(listOf("made_for_you")), told, "before the server has answered")
            Reply.Fail(999, "busy")
        }
        assertFalse(rows.show(PLAYED, false))
        assertEquals(listOf(listOf("made_for_you"), listOf("recently_played", "made_for_you")), told)
    }

    @Test fun anAccountThatIsLeftMeanwhileIsNotWritten() = runTest {
        val rows = homeRows()
        rows.read()
        server.on("auth/me") {
            account = "two"
            Reply.Ok(user())
        }
        assertFalse(rows.show(FORGOTTEN, true))
        assertTrue(written.isEmpty())
    }

    @Test fun changesInARowAreAllKept() = runTest {
        val rows = homeRows()
        rows.read()
        val changes = listOf(async { rows.show(FORGOTTEN, true) }, async { rows.reorder(listOf(MADE, PLAYED)) }, async { rows.show(PLAYED, false) })
        assertTrue(changes.all { it.await() })
        assertEquals(listOf("Made for you", "Forgotten albums"), rows.names()())
        assertEquals(saved(quoted(PLAYED), quoted(FORGOTTEN), quoted(MADE, FORGOTTEN, PLAYED)), preferences["discover.rows"])
    }

    @Test fun aReadThatAChangeOvertookDoesNotUndoIt() = runTest {
        val rows = homeRows()
        rows.read()
        val old = user()
        server.on("auth/me") { Reply.Ok(old) }
        server.on("music/recommendations") { Reply.Silent }
        val reading = async { rows.read() }
        runCurrent()
        assertTrue(rows.show(PLAYED, false))
        reading.cancel()
        assertEquals(listOf("Made for you"), rows.names()())
    }

    @Test fun aNameOfTheUsersOwnGoesUnderAKeyOfItsOwn() = runTest {
        val before = preferences
        val rows = homeRows()
        rows.read()
        assertTrue(rows.rename(PLAYED, "  Lately  "))
        assertEquals(JsonObject(before + ("casaamp.home.titles" to json("""{"$PLAYED":"Lately"}"""))), written.single(), "the layout of the web app stays as it was")
        val row = rows.read().first()
        assertEquals("Lately" to "Recently played", row.name to row.serverName)
        listOf("", "Recently played").forEach { name ->
            assertTrue(rows.rename(PLAYED, "Lately"))
            assertTrue(rows.rename(PLAYED, name))
            assertEquals(before, preferences)
        }
    }

    @Test fun aResetLeavesTheServersOwnRowsAndNames() = runTest {
        val rows = homeRows()
        rows.read()
        assertFalse(rows.isArranged.first())
        rows.show(PLAYED, false)
        rows.rename(MADE, "Mine")
        assertTrue(rows.isArranged.first())
        assertTrue(rows.reset())
        assertFalse(rows.isArranged.first())
        assertEquals(listOf("Recently played", "Made for you"), rows.names()())
        assertEquals(saved(), preferences["discover.rows"], "an empty layout, as without one the web app would read its older keys")
        assertFalse("casaamp.home.titles" in preferences)
        assertEquals(JsonPrimitive("dark"), preferences["theme"])
    }
}
