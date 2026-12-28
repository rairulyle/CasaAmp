package com.skullpluggery.casaamp.core.statistics

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun mapping(type: String, id: String, name: String, provider: String = "library", available: Boolean = true) =
    """{"item_id":"$id","provider":"$provider","name":"$name","version":"","sort_name":"$name","uri":"$provider://$type/$id",
        "external_ids":[],"is_playable":true,"media_type":"$type","available":$available,"year":null,
        "image":{"type":"thumb","path":"$id.png","provider":"files","remotely_accessible":false,"proxy_id":"p$id"}}"""

private val PLAYS = """[{"timestamp":"2026-12-25","value":4},{"timestamp":"2026-12-26","value":0},{"timestamp":"2026-12-27","value":9}]"""

private val TOP_TRACKS = """[{"item":${mapping("track", "31", "Slow Tide")},"play_count":7,"rank":1},
    {"item":${mapping("track", "x9", "Glass Hours", provider = "spotify")},"play_count":3},
    {"item":${mapping("track", "77", "Gone Song", available = false)},"play_count":2},
    {"play_count":2}]"""

private val TOP_ALBUMS = """[{"item":${mapping("album", "21", "Quiet Hours")},"play_count":10}]"""

private val TOP_ARTISTS = """[{"name":"The Example Band","minutes":75.4,"item":${mapping("artist", "5", "The Example Band")}},
    {"name":"Nobody","minutes":3.0,"item":null}]"""

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsRepositoryTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, String>>()

    private fun on(command: String, reply: (JsonObject?) -> Reply) = server.on(command) { args ->
        sent += command to args.toString()
        reply(args)
    }

    private fun reply(command: String, json: String) = on(command) { Reply.Ok(maJson.parseToJsonElement(json)) }

    private fun history(plays: String = PLAYS) {
        reply("statistics/plays_over_time", plays)
        reply("statistics/listening_time", TOP_ARTISTS)
        on("statistics/top_items") { args ->
            Reply.Ok(maJson.parseToJsonElement(if (args?.get("media_type")?.jsonPrimitive?.content == "album") TOP_ALBUMS else TOP_TRACKS))
        }
    }

    private suspend fun TestScope.repository(): StatisticsRepository {
        val client = signedIn(server).client
        runCurrent()
        val decoding = StandardTestDispatcher(testScheduler)
        return StatisticsRepository(client, LibraryRepository(client, decoding), timeZone = { "Europe/Amsterdam" }, decoding)
    }

    @Test fun statisticsAreOfferedFromTheFirstServerThatHasThem() {
        fun ready(version: String) = SessionState.Ready(ServerInfo("srv", version, 65), "dev", 1, "http://music.example.com:8095")
        fun connecting(server: ServerInfo?) = SessionState.Connecting("http://music.example.com:8095", "dev", server)
        assertTrue(ready("2.11.0").offersStatistics)
        assertTrue(ready("2.11.1").offersStatistics)
        assertFalse(ready("2.10.16").offersStatistics)
        assertTrue(connecting(ServerInfo("srv", "2.11.1", 65)).offersStatistics)
        assertFalse(connecting(null).offersStatistics)
        assertFalse(SessionState.SignedOut().offersStatistics)
    }

    @Test fun readsTheFourRepliesOfAPeriod() = runTest {
        history()
        val stats = repository().listening(StatsPeriod.LAST_7_DAYS)

        assertEquals(13, stats.totalPlays)
        assertEquals(PlayBucket("2026-12-27", 9), stats.busiestDay)
        assertEquals(listOf("Slow Tide" to 7, "Glass Hours" to 3, "Gone Song" to 2), stats.topTracks.map { it.item.name to it.plays })
        assertEquals(listOf(true, true, false), stats.topTracks.map { it.item.available })
        assertEquals("p31", stats.topTracks.first().item.art?.proxyId)
        assertEquals(listOf("Quiet Hours" to 10), stats.topAlbums.map { it.item.name to it.plays })
        assertEquals(listOf("The Example Band" to 75.4), stats.topArtists.map { it.artist.name to it.minutes })
        assertEquals(MediaType.ARTIST, stats.topArtists.single().artist.mediaType)
    }

    @Test fun sendsThePeriodTheZoneAndTheLimits() = runTest {
        history()
        repository().listening(StatsPeriod.LAST_30_DAYS)
        assertEquals(
            setOf(
                "statistics/plays_over_time" to """{"period":"month","timezone":"Europe/Amsterdam","granularity":"day"}""",
                "statistics/top_items" to """{"period":"month","timezone":"Europe/Amsterdam","media_type":"track","limit":10}""",
                "statistics/top_items" to """{"period":"month","timezone":"Europe/Amsterdam","media_type":"album","limit":10}""",
                "statistics/listening_time" to """{"period":"month","timezone":"Europe/Amsterdam","group_by":"artist","limit":10}""",
            ),
            sent.toSet(),
        )
        assertEquals(4, sent.size)
    }

    @Test fun longPeriodsComeInMonthsAndNameNoBusiestDay() = runTest {
        history("""[{"timestamp":"2026-11","value":40},{"timestamp":"2026-12","value":60}]""")
        val stats = repository().listening(StatsPeriod.ALL_TIME)
        assertEquals("""{"period":"all_time","timezone":"Europe/Amsterdam","granularity":"month"}""", sent.toMap()["statistics/plays_over_time"])
        assertEquals(100, stats.totalPlays)
        assertNull(stats.busiestDay)
    }

    @Test fun anEmptyHistoryIsNoPlays() = runTest {
        listOf("plays_over_time", "listening_time", "top_items").forEach { reply("statistics/$it", "[]") }
        val repository = repository()
        assertEquals(
            ListeningStats(StatsPeriod.LAST_7_DAYS, emptyList(), emptyList(), emptyList(), emptyList()),
            repository.listening(StatsPeriod.LAST_7_DAYS),
        )
        assertEquals(0, repository.listening(StatsPeriod.LAST_7_DAYS).totalPlays)
        assertNull(repository.firstDay())
    }

    @Test fun homeGetsTheAvailableArtistsOfTheLast30Days() = runTest {
        reply("auth/me", """{"role":"user"}""")
        reply(
            "statistics/listening_time",
            """[{"minutes":75.4,"item":${mapping("artist", "5", "The Example Band")}},{"minutes":9.0,"item":${mapping("artist", "6", "Gone Band", available = false)}}]""",
        )
        assertEquals(listOf("The Example Band"), repository().homeArtists().map { it.name })
        assertEquals("""{"period":"month","timezone":"Europe/Amsterdam","group_by":"artist","limit":10}""", sent.toMap()["statistics/listening_time"])
    }

    @Test fun homeAsksNothingForAGuest() = runTest {
        reply("auth/me", """{"role":"guest"}""")
        assertEquals(emptyList(), repository().homeArtists())
        assertEquals(listOf("auth/me"), sent.map { it.first })
    }

    @Test fun theFirstDayIsTheFirstBucketOfAllTime() = runTest {
        history()
        assertEquals("2026-12-25", repository().firstDay())
        assertEquals("""{"period":"all_time","timezone":"Europe/Amsterdam","granularity":"day"}""", sent.single().second)
    }

    @Test fun aServerWithoutTheCommandsIsUnsupported() = runTest {
        assertFailsWith<StatisticsUnsupportedException> { repository().listening(StatsPeriod.LAST_7_DAYS) }
    }

    @Test fun anyOtherErrorStaysAnError() = runTest {
        history()
        on("statistics/listening_time") { Reply.Fail(3, "Invalid timezone") }
        assertEquals(3, assertFailsWith<MaException> { repository().listening(StatsPeriod.LAST_7_DAYS) }.errorCode)
    }

    @Test fun tracksGetTheirArtistsAndAFailedOneStaysAsItWas() = runTest {
        history()
        on("music/tracks/get") { args ->
            if (args?.get("item_id")?.jsonPrimitive?.content != "31") return@on Reply.Fail(2, "not found")
            Reply.Ok(maJson.parseToJsonElement("""{"item_id":"31","provider":"library","name":"Slow Tide","uri":"library://track/31","media_type":"track",
                "duration":215.4,"artists":[${mapping("artist", "5", "The Example Band")}],"album":${mapping("album", "21", "Quiet Hours")}}"""))
        }
        val repository = repository()
        val before = repository.listening(StatsPeriod.LAST_7_DAYS).topTracks
        val after = repository.withArtists(before)

        assertEquals("The Example Band", after[0].item.artistNames)
        assertEquals("Quiet Hours", after[0].item.album?.name)
        assertEquals(before.drop(1), after.drop(1))
        assertEquals(before.map { it.plays }, after.map { it.plays })
        assertEquals(2, sent.count { it.first == "music/tracks/get" })
    }

    @Test fun aTotalThatFailsCostsNoOther() = runTest {
        mapOf("artists" to 25, "albums" to 74, "tracks" to 612).forEach { (kind, count) -> reply("music/$kind/count", "$count") }
        on("music/playlists/count") { Reply.Fail(999, "boom") }
        val first = repository().libraryTotals()
        assertEquals(LibraryTotals(25, 74, 612, playlists = null), first)
        assertEquals(LibraryTotals(26, 74, 612, 8), LibraryTotals(26, null, null, 8).filledFrom(first))
    }

    @Test fun libraryTotalsCountAlbumArtistsOnly() = runTest {
        mapOf("artists" to 25, "albums" to 74, "tracks" to 612, "playlists" to 8).forEach { (kind, count) -> reply("music/$kind/count", "$count") }
        assertEquals(LibraryTotals(artists = 25, albums = 74, tracks = 612, playlists = 8), repository().libraryTotals())
        assertEquals("""{"album_artists_only":true}""", sent.toMap()["music/artists/count"])
        assertEquals("{}", sent.toMap()["music/albums/count"])
    }
}
