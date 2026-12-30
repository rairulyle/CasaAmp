package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ListenedLogTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private val episode = MediaItem("p-1", "files--x", name = "One", uri = "files--x://podcast_episode/p-1", mediaType = MediaType.PODCAST_EPISODE, resumePositionMs = 60_000)

    private suspend fun TestScope.log(): ListenedLog {
        server.on("auth/me") { Reply.Ok(maJson.parseToJsonElement("""{"user_id":"me"}""")) }
        listOf("music/mark_played", "music/mark_unplayed").forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
        val signedIn = signedIn(server)
        return ListenedLog(signedIn.client, signedIn.session, backgroundScope).also { runCurrent() }
    }

    private suspend fun TestScope.told(user: String?, played: Boolean, seconds: Int) {
        val whose = user?.let { "\"$it\"" }
        server.push("""{"event":"playlog_updated","object_id":"${episode.uri}","data":{"uri":"${episode.uri}","media_type":"podcast_episode","fully_played":$played,"seconds_played":$seconds,"userid":$whose}}""")
        runCurrent()
    }

    @Test fun aMarkNamesTheItemAsItWasListedAndShowsAtOnce() = runTest {
        val log = log()
        assertEquals(Listened.Partly(60), log.known.value.of(episode))
        log.mark(episode, PlayedMark.PLAYED)
        assertEquals(Listened.Played, log.known.value.of(episode))
        log.mark(episode, PlayedMark.UNPLAYED)
        assertEquals(Listened.New, log.known.value.of(episode))
        assertEquals(listOf("music/mark_played", "music/mark_unplayed"), sent.map { it.first })
        assertEquals(
            mapOf("item_id" to "p-1", "provider" to "files--x", "name" to "One", "uri" to episode.uri, "media_type" to "podcast_episode").mapValues { JsonPrimitive(it.value) },
            (sent.first().second?.get("media_item") as JsonObject).toMap(),
        )
    }

    @Test fun aMarkTheServerRefusesDoesNotShow() = runTest {
        val log = log()
        server.on("music/mark_played") { Reply.Fail(22, "no") }
        assertFailsWith<MaException> { log.mark(episode, PlayedMark.PLAYED) }
        assertEquals(Listened.Partly(60), log.known.value.of(episode))
    }

    @Test fun whatChangedElsewhereShowsUnlessItIsAnotherUsers() = runTest {
        val log = log()
        told("someone", played = true, seconds = 0)
        assertEquals(Listened.Partly(60), log.known.value.of(episode))
        told("me", played = false, seconds = 90)
        assertEquals(Listened.Partly(90), log.known.value.of(episode))
        told(null, played = true, seconds = 0)
        assertEquals(Listened.Played, log.known.value.of(episode))
        assertNull(log.known.value.of(MediaItem("1", uri = episode.uri, mediaType = MediaType.TRACK)))
    }
}
