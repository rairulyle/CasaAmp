package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val SERVER_TIME = 1_700_000_010.5
private val PAUSED_QUEUE = Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")
private val LIVING_AWAY = Fixtures.LIVING_ROOM.replace("\"available\":true", "\"available\":false")

@OptIn(ExperimentalCoroutinesApi::class)
class GlanceTest {
    private val server = FakeMaServer()
    private var queuesJson = Fixtures.QUEUES
    private val sent = mutableListOf<String>()
    private val shown = mutableListOf<Glance>()

    init {
        server.on("players/all") { Reply.Ok(maJson.parseToJsonElement(Fixtures.PLAYERS)) }
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(queuesJson)) }
        server.on("player_queues/items") { Reply.Ok(maJson.parseToJsonElement("[]")) }
        (listOf("previous", "next", "play_pause").map { "player_queues/$it" } + listOf("play", "pause").map { "players/cmd/$it" }).forEach { command ->
            server.on(command) {
                sent += command
                Reply.Ok(null)
            }
        }
    }

    private class Stack(val glances: Glances, val session: MaSession)

    private suspend fun TestScope.stack(): Stack {
        server.on("time") { Reply.Ok(JsonPrimitive(SERVER_TIME)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val players = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val settings = MapSettings()
        val speaker = SelectedSpeaker(players, queues, clock, signedIn.session, settings, Preferences(settings), backgroundScope)
        val glances = Glances(signedIn.session, speaker, signedIn.client::verify, backgroundScope)
        glances.current.filterNotNull().onEach(shown::add).launchIn(backgroundScope)
        runCurrent()
        return Stack(glances, signedIn.session)
    }

    private suspend fun TestScope.event(name: String, objectId: String, data: String) {
        server.push("""{"event":"$name","object_id":"$objectId","data":$data}""")
        runCurrent()
    }

    @Test fun showsWhatTheSelectedSpeakerPlaysAsNowPlayingDoes() = runTest {
        stack()
        val track = assertIs<Glance.Track>(shown.single())
        assertEquals("Neon Rain", track.title)
        assertEquals("Living Room", track.speakerName)
        assertTrue(track.isPlaying)
        assertTrue(track.canSkip)
    }

    @Test fun changesOnlyWithWhatShows() = runTest {
        stack()
        event("queue_time_updated", "living", "41.0")
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true"))
        assertEquals(1, shown.size)
        event("queue_updated", "living", PAUSED_QUEUE)
        assertEquals(listOf(true, false), shown.map { (it as Glance.Track).isPlaying })
    }

    @Test fun aSpeakerThatIsAwayPlaysNothing() = runTest {
        stack()
        event("player_updated", "living", LIVING_AWAY)
        assertEquals(1, shown.size, "it may be back at once")
        advanceTimeBy(2_001)
        assertEquals(Glance.NothingPlaying, shown.last())
    }

    @Test fun aBriefBlankDoesNotShow() = runTest {
        stack()
        event("player_updated", "living", LIVING_AWAY)
        advanceTimeBy(1_000)
        event("player_updated", "living", Fixtures.LIVING_ROOM)
        advanceTimeBy(5_000)
        assertEquals(1, shown.size)
    }

    @Test fun signingOutForgetsTheTrack() = runTest {
        val stack = stack()
        stack.session.signOut()
        advanceTimeBy(2_001)
        assertEquals(Glance.NothingPlaying, shown.last())
    }

    @Test fun aLostConnectionKeepsWhatShows() = runTest {
        stack()
        server.refuse = true
        server.drop()
        advanceTimeBy(60_000)
        assertIs<Glance.Track>(shown.single())
    }

    @Test fun everyCommandSaysWhatItMeansWhateverTheStateIs() = runTest {
        val glances = stack().glances
        GlanceCommand.entries.forEach { glances.press(it) }
        assertEquals(listOf("player_queues/previous", "players/cmd/play", "players/cmd/pause", "player_queues/next"), sent)
    }

    @Test fun aPressWaitsForTheConnection() = runTest {
        val glances = stack().glances
        server.refuse = true
        server.drop()
        runCurrent()
        backgroundScope.launch { glances.press(GlanceCommand.PAUSE) }
        advanceTimeBy(500)
        server.refuse = false
        advanceTimeBy(5_000)
        assertEquals(listOf("players/cmd/pause"), sent)
        assertIs<Glance.Track>(shown.single())
    }

    @Test fun aPressFindsOutThatTheConnectionIsDead() = runTest {
        val glances = stack().glances
        server.on("time") { Reply.Silent }
        backgroundScope.launch { glances.press(GlanceCommand.NEXT) }
        advanceTimeBy(6_500)
        assertEquals(listOf("player_queues/next"), sent)
        assertEquals(2, server.openCount)
    }

    @Test fun aPressThatReachesNoServerShowsNothingPlayingUntilItIsBack() = runTest {
        val glances = stack().glances
        server.refuse = true
        server.drop()
        runCurrent()
        val start = testScheduler.currentTime
        glances.press(GlanceCommand.PLAY)
        assertTrue(testScheduler.currentTime - start < 10_000)
        runCurrent()
        assertEquals(Glance.NothingPlaying, shown.last())
        assertTrue(sent.isEmpty())

        server.refuse = false
        advanceTimeBy(16_000)
        assertIs<Glance.Track>(shown.last())
    }

    @Test fun aPressWhileSignedOutEnds() = runTest {
        val stack = stack()
        stack.session.signOut()
        stack.glances.press(GlanceCommand.PLAY)
        runCurrent()
        assertEquals(Glance.NothingPlaying, shown.last())
        assertTrue(sent.isEmpty())
    }

    @Test fun aRefusedPressLeavesWhatShows() = runTest {
        server.on("player_queues/next") { Reply.Fail(999, "no") }
        val glances = stack().glances
        glances.press(GlanceCommand.NEXT)
        advanceTimeBy(5_000)
        assertIs<Glance.Track>(shown.single())
    }
}
