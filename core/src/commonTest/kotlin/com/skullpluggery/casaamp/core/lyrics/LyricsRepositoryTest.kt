package com.skullpluggery.casaamp.core.lyrics

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

private fun trackJson(id: String, metadata: String) =
    """{"item_id":"$id","provider":"library","name":"Kettle Weather","media_type":"track","uri":"library://track/$id",""" +
        """"duration":200,"x_future_key":{"nested":[1,2,{"deep":true}]},"provider_mappings":[],"metadata":$metadata}"""

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsRepositoryTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private val tracks = mutableMapOf<String, String>()
    private var baseUrl = "https://music.example.com"
    private var lookup: Reply = Reply.Ok(JsonArray(listOf(JsonNull, JsonNull)))

    init {
        server.on("music/tracks/get") { args ->
            sent += "music/tracks/get" to args
            val id = args!!.getValue("item_id").jsonPrimitive.content
            tracks[id]?.let { Reply.Ok(maJson.parseToJsonElement(it)) } ?: Reply.Fail(2, "not found")
        }
        server.on("metadata/get_track_lyrics") { args ->
            sent += "metadata/get_track_lyrics" to args
            lookup
        }
    }

    private suspend fun TestScope.repository(): LyricsRepository {
        val signedIn = signedIn(server)
        runCurrent()
        return LyricsRepository(signedIn.client, { baseUrl }, StandardTestDispatcher(testScheduler), testTimeSource)
    }

    private fun commands() = sent.map { it.first }

    @Test fun usesStoredLrcWithoutSecondCall() = runTest {
        tracks["1"] = trackJson("1", """{"lyrics":"plain words","lrc_lyrics":"[00:01.00]timed words"}""")
        tracks["2"] = trackJson("2", """{"lyrics":"only plain\nwords","lrc_lyrics":null}""")
        val repository = repository()
        assertEquals(Lyrics.Synced(listOf(LyricLine(1_000, "timed words"))), repository.lyrics("1", "library"))
        assertEquals(Lyrics.Plain("only plain\nwords"), repository.lyrics("2", "library"))
        assertEquals(listOf("music/tracks/get", "music/tracks/get"), commands())
        assertEquals("library", sent.first().second!!.getValue("provider_instance_id_or_domain").jsonPrimitive.content)
    }

    @Test fun fallsBackToGetTrackLyricsWithTheServersOwnJson() = runTest {
        tracks["3"] = trackJson("3", """{"images":[],"lyrics":null,"lrc_lyrics":null,"x_meta":"kept"}""")
        lookup = Reply.Ok(maJson.parseToJsonElement("""["looked up", "[00:02.50]looked up"]"""))
        val repository = repository()
        assertEquals(Lyrics.Synced(listOf(LyricLine(2_500, "looked up"))), repository.lyrics("3", "library"))
        assertEquals(listOf("music/tracks/get", "metadata/get_track_lyrics"), commands())
        assertEquals(maJson.parseToJsonElement(tracks.getValue("3")), sent.last().second!!.getValue("track").jsonObject)
    }

    @Test fun fallbackWithNothingFoundIsNone() = runTest {
        tracks["4"] = trackJson("4", """{"images":[]}""")
        val repository = repository()
        assertEquals(Lyrics.None, repository.lyrics("4", "library"))
        lookup = Reply.Ok(JsonArray(listOf(JsonPrimitive("plain only"), JsonNull)))
        tracks["5"] = trackJson("5", """{"lyrics":"  ","lrc_lyrics":""}""")
        assertEquals(Lyrics.Plain("plain only"), repository.lyrics("5", "library"))
    }

    @Test fun cachesPerTrack() = runTest {
        tracks["1"] = trackJson("1", """{"lrc_lyrics":"[00:01.00]one"}""")
        tracks["2"] = trackJson("2", """{"images":[]}""")
        val repository = repository()
        repository.lyrics("1", "library")
        repository.lyrics("1", "library")
        repository.lyrics("2", "library")
        repository.lyrics("2", "library")
        assertEquals(listOf("music/tracks/get", "music/tracks/get", "metadata/get_track_lyrics"), commands())
        repository.lyrics("1", "other")
        assertEquals(4, commands().size)
    }

    @Test fun aTrackWithoutLyricsIsAskedForAgainLater() = runTest {
        tracks["1"] = trackJson("1", """{"images":[]}""")
        val repository = repository()
        assertEquals(Lyrics.None, repository.lyrics("1", "library"))
        lookup = Reply.Ok(maJson.parseToJsonElement("""[null, "[00:01.00]at last"]"""))
        advanceTimeBy(9 * 60_000)
        assertEquals(Lyrics.None, repository.lyrics("1", "library"))
        advanceTimeBy(60_001)
        val found = Lyrics.Synced(listOf(LyricLine(1_000, "at last")))
        assertEquals(found, repository.lyrics("1", "library"))
        advanceTimeBy(3_600_000)
        assertEquals(found, repository.lyrics("1", "library"))
        assertEquals(4, commands().size)
    }

    @Test fun failureGivesNullAndIsNotCached() = runTest {
        val repository = repository()
        assertEquals(null, repository.lyrics("1", "library"))
        tracks["1"] = trackJson("1", """{"images":[]}""")
        lookup = Reply.Fail(999, "lookup failed")
        assertEquals(null, repository.lyrics("1", "library"))
        lookup = Reply.Ok(maJson.parseToJsonElement("""[null, "[00:01.00]at last"]"""))
        assertEquals(Lyrics.Synced(listOf(LyricLine(1_000, "at last"))), repository.lyrics("1", "library"))
        assertEquals(5, commands().size)
    }

    @Test fun lyricsAreNotSharedBetweenServers() = runTest {
        tracks["1"] = trackJson("1", """{"lrc_lyrics":"[00:01.00]home server"}""")
        val repository = repository()
        assertEquals(Lyrics.Synced(listOf(LyricLine(1_000, "home server"))), repository.lyrics("1", "library"))
        baseUrl = "https://other.example.com"
        tracks["1"] = trackJson("1", """{"lrc_lyrics":"[00:02.00]other server"}""")
        assertEquals(Lyrics.Synced(listOf(LyricLine(2_000, "other server"))), repository.lyrics("1", "library"))
        baseUrl = "https://music.example.com"
        assertEquals(Lyrics.Synced(listOf(LyricLine(1_000, "home server"))), repository.lyrics("1", "library"))
        assertEquals(2, commands().size)
    }

    @Test fun theCacheKeepsOnlyTheMostRecentTracks() = runTest {
        (1..101).forEach { tracks["$it"] = trackJson("$it", """{"lrc_lyrics":"[00:01.00]track $it"}""") }
        val repository = repository()
        (1..100).forEach { repository.lyrics("$it", "library") }
        repository.lyrics("1", "library")
        assertEquals(100, commands().size)
        repository.lyrics("101", "library")
        repository.lyrics("1", "library")
        assertEquals(101, commands().size)
        repository.lyrics("2", "library")
        assertEquals(102, commands().size)
    }

    @Test fun notConnectedGivesNull() = runTest {
        tracks["1"] = trackJson("1", """{"lrc_lyrics":"[00:01.00]one"}""")
        val repository = repository()
        server.refuse = true; server.drop(); runCurrent()
        assertEquals(null, repository.lyrics("1", "library"))
        server.refuse = false
    }
}
