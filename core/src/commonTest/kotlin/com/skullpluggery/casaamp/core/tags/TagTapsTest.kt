package com.skullpluggery.casaamp.core.tags

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private const val ALBUM = "library://album/21"

@OptIn(ExperimentalCoroutinesApi::class)
class TagTapsTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    init {
        server.on("players/all") { Reply.Ok(maJson.parseToJsonElement(Fixtures.PLAYERS)) }
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(Fixtures.QUEUES)) }
        server.on("time") { Reply.Ok(JsonPrimitive(1_700_000_010.5)) }
        listOf("player_queues/play_media", "player_queues/transfer", "players/cmd/play", "players/cmd/volume_set").forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
    }

    private class Stack(val taps: TagTaps, val speaker: SelectedSpeaker, val session: MaSession)

    private suspend fun TestScope.stack(): Stack {
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val players = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val settings = MapSettings()
        val speaker = SelectedSpeaker(players, queues, clock, signedIn.session, settings, Preferences(settings), backgroundScope)
        return Stack(TagTaps(signedIn.session, players, queues, speaker), speaker, signedIn.session)
    }

    private fun commands() = sent.map { it.first }
    private fun arg(command: String, key: String) = sent.single { it.first == command }.second!!.getValue(key).jsonPrimitive.content

    @Test fun anItemPlaysOnItsSpeakerWhichIsThenSelected() = runTest {
        val stack = stack()
        val outcome = stack.taps.act(PlayTag(ALBUM, "kitchen", 30))
        runCurrent()
        assertEquals(TapOutcome(TapResult.PLAYING, "Kitchen"), outcome)
        assertEquals(listOf("players/cmd/volume_set", "player_queues/play_media"), commands())
        assertEquals("30", arg("players/cmd/volume_set", "volume_level"))
        assertEquals("kitchen", arg("player_queues/play_media", "queue_id"))
        assertEquals("replace", arg("player_queues/play_media", "option"))
        assertEquals("kitchen", stack.speaker.selected.value?.playerId)
    }

    @Test fun anItemAlonePlaysOnTheSelectedSpeaker() = runTest {
        assertEquals(TapOutcome(TapResult.PLAYING, "Living Room"), stack().taps.act(PlayTag(ALBUM)))
        assertEquals("living", arg("player_queues/play_media", "queue_id"))
    }

    @Test fun aSpeakerAloneTakesOverTheMusic() = runTest {
        val stack = stack()
        assertEquals(TapOutcome(TapResult.MOVED, "Kitchen"), stack.taps.act(PlayTag(speaker = "kitchen")))
        runCurrent()
        assertEquals("living" to "kitchen", arg("player_queues/transfer", "source_queue_id") to arg("player_queues/transfer", "target_queue_id"))
        assertEquals("kitchen", stack.speaker.selected.value?.playerId)
    }

    @Test fun aSpeakerThatIsNotHereGetsNoCommand() = runTest {
        val taps = stack().taps
        listOf("patio", "office", "elsewhere").forEach {
            assertEquals(TapOutcome(TapResult.SPEAKER_MISSING), taps.act(PlayTag(ALBUM, it, 30)))
        }
        assertEquals(emptyList(), commands())
    }

    @Test fun anItemTheServerDoesNotHaveChangesNoSelection() = runTest {
        server.on("player_queues/play_media") { Reply.Fail(2, "not found") }
        val stack = stack()
        assertFailsWith<MaException> { stack.taps.act(PlayTag(ALBUM, "kitchen")) }
        runCurrent()
        assertEquals("living", stack.speaker.selected.value?.playerId)
    }

    @Test fun signedOutATapDoesNothing() = runTest {
        val stack = stack()
        stack.session.signOut()
        assertNull(stack.taps.act(PlayTag(ALBUM, "kitchen")))
        assertNull(stack.taps.act(null))
        assertEquals(emptyList(), commands())
    }

    @Test fun aTapWaitsForTheScreenAndTheLastOneCounts() = runTest {
        val taps = stack().taps
        taps.tap("casaamp://tag?speaker=living")
        taps.tap("casaamp://tag?speaker=kitchen")
        assertEquals(PlayTag(speaker = "kitchen"), taps.tapped.first())
        taps.tap("casaamp://tag?nonsense")
        assertNull(taps.tapped.first())
        assertEquals(TapOutcome(TapResult.UNREADABLE), taps.act(null))
    }
}
