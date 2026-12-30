package com.skullpluggery.casaamp.core.queues

import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.SignedIn
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class QueuesRepositoryTest {
    private val server = FakeMaServer()
    private var queuesJson = Fixtures.QUEUES
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    init {
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(queuesJson)) }
        server.on("time") { Reply.Ok(JsonPrimitive(1000.0)) }
        server.on("player_queues/items") { args ->
            sent += "player_queues/items" to args
            Reply.Ok(maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS))
        }
        COMMANDS.forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
    }

    private class Ready(val repository: QueuesRepository, val clock: ServerClock, val signedIn: SignedIn)

    private suspend fun TestScope.ready(): Ready {
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) {
            400.0 + testScheduler.currentTime / 1000.0
        }
        val repository = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        runCurrent()
        return Ready(repository, clock, signedIn)
    }

    private fun allCalls() = server.received.count { it["command"]?.jsonPrimitive?.content == "player_queues/all" }

    private suspend fun TestScope.event(name: String, objectId: String, data: String) {
        server.push("""{"event":"$name","object_id":"$objectId","data":$data}""")
        runCurrent()
    }

    @Test fun loadsQueuesWhenReadyAndRefetchesOnNewSeq() = runTest {
        val repository = ready().repository
        assertEquals(setOf("living", "kitchen"), repository.queues.value.keys)
        assertEquals(1, allCalls())
        queuesJson = "[${Fixtures.EMPTY_QUEUE}]"
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(setOf("kitchen"), repository.queues.value.keys)
    }

    @Test fun removingAnItemTheSpeakerHoldsDoesNothing() = runTest {
        var code = 12
        server.on("player_queues/delete_item") { Reply.Fail(code, "refused") }
        val repository = ready().repository
        repository.deleteItem("living", "qi-3")
        listOf(3, 10, 22).forEach {
            code = it
            assertEquals(it, assertFailsWith<MaException> { repository.deleteItem("living", "qi-3") }.errorCode)
        }
    }

    @Test fun aSlowStartOfPlaybackIsWaitedFor() = runTest {
        server.on("player_queues/play_media") { Reply.Silent }
        val repository = ready().repository
        val play = async { repository.playMedia("living", listOf("library://album/1"), PlayOption.REPLACE, startItem = null) }
        advanceTimeBy(65_000)
        server.push("""{"message_id":"${server.received.last().getValue("message_id").jsonPrimitive.content}","result":null}""")
        play.await()
    }

    @Test fun onlyWhatStartsPlaybackIsWaitedForLonger() = runTest {
        val slow = listOf("play_media", "resume", "play_index", "play_pause", "next", "previous", "skip", "seek", "transfer")
        (slow + "pause").forEach { server.on("player_queues/$it") { Reply.Silent } }
        val repository = ready().repository
        suspend fun waited(command: suspend QueuesRepository.() -> Unit): Long {
            val before = currentTime
            assertFailsWith<NoReplyException> { repository.command() }
            return currentTime - before
        }
        val starts = listOf<suspend QueuesRepository.() -> Unit>(
            { playMedia("living", listOf("library://album/1"), PlayOption.REPLACE, startItem = null) },
            { resume("living") },
            { playIndex("living", "qi-1") },
            { playPause("living") },
            { next("living") },
            { previous("living") },
            { skip("living", 10) },
            { seek("living", 10) },
            { transfer("living", "kitchen") },
        )
        assertEquals(listOf(75_000L), starts.map { waited(it) }.distinct())
        assertEquals(30_000, waited { pause("living") })
    }

    @Test fun queueUpdatedReplacesQueue() = runTest {
        val repository = ready().repository
        val shuffled = Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true")
        event("queue_updated", "living", shuffled)
        assertEquals(true, repository.queues.value.getValue("living").shuffleEnabled)
        event("queue_added", "den", """{"queue_id":"den","display_name":"Den"}""")
        assertEquals(setOf("living", "kitchen", "den"), repository.queues.value.keys)
    }

    @Test fun anUpdateThatCannotBeReadHasTheQueuesReadAgain() = runTest {
        val repository = ready().repository
        queuesJson = "[${Fixtures.EMPTY_QUEUE}]"
        event("queue_updated", "living", "42")
        assertEquals(setOf("kitchen"), repository.queues.value.keys)
        assertEquals(2, allCalls())
    }

    @Test fun queueTimeUpdatedSetsElapsedAndStampsServerNow() = runTest {
        val (repository, clock) = ready().let { it.repository to it.clock }
        advanceTimeBy(3_000)
        event("queue_time_updated", "living", "95.5")
        val queue = repository.queues.value.getValue("living")
        assertEquals(95.5, queue.elapsedTime)
        assertEquals(1003.0, queue.elapsedTimeLastUpdated, 1e-9)
        assertEquals(clock.now(), queue.elapsedTimeLastUpdated, 1e-9)
        val before = repository.queues.value
        event("queue_time_updated", "nowhere", "5.0")
        event("queue_time_updated", "living", "\"soon\"")
        assertEquals(before, repository.queues.value)
    }

    @Test fun timeEventBeforeTheClockIsMeasuredKeepsTheServerStamp() = runTest {
        var failing = true
        server.on("time") { if (failing) Reply.Fail(999, "boom") else Reply.Ok(JsonPrimitive(1000.0)) }
        val (repository, clock) = ready().let { it.repository to it.clock }
        assertFalse(clock.measured)
        val before = repository.queues.value.getValue("living")
        event("queue_time_updated", "living", "95.5")
        assertEquals(before, repository.queues.value.getValue("living"))

        failing = false
        advanceTimeBy(1_001); runCurrent()
        assertTrue(clock.measured)
        event("queue_time_updated", "living", "95.5")
        val queue = repository.queues.value.getValue("living")
        assertEquals(95.5, queue.elapsedTime)
        assertEquals(clock.now(), queue.elapsedTimeLastUpdated, 1e-9)
    }

    private fun QueuesRepository.position(clock: ServerClock) = queues.value.getValue("living").positionAt(clock.now())

    /* From a speaker still busy with a longer track, after the next one was announced. */
    @Test fun aTimePastTheEndOfTheTrackIsNotItsOwn() = runTest {
        val (repository, clock) = ready().let { it.repository to it.clock }
        event("queue_time_updated", "living", "10.0")
        event("queue_time_updated", "living", "300.0")
        assertEquals(10.0, repository.position(clock), 1e-6)
    }

    /* As the server sends them when a track ends by itself: the time of the next one, half a second later its name. */
    @Test fun theStartOfTheNextTrackIsNotShownOnTheOneThatEnds() = runTest {
        val (repository, clock) = ready().let { it.repository to it.clock }
        event("queue_time_updated", "living", "214.5")
        advanceTimeBy(600)
        event("queue_time_updated", "living", "0.1")
        assertEquals(215.0, repository.position(clock), 1e-6)
    }

    @Test fun aRepeatedTrackIsBelievedToBeginAgainWithTheSecondTime() = runTest {
        val (repository, clock) = ready().let { it.repository to it.clock }
        repeat(2) {
            event("queue_time_updated", "living", "214.9")
            event("queue_time_updated", "living", "0.1")
            event("queue_time_updated", "living", "0.6")
            assertEquals(0.6, repository.position(clock), 1e-6)
        }
    }

    @Test fun aSeekBackToTheStartFromTheMiddleIsShown() = runTest {
        val (repository, clock) = ready().let { it.repository to it.clock }
        event("queue_time_updated", "living", "100.0")
        event("queue_time_updated", "living", "0.0")
        assertEquals(0.0, repository.position(clock), 1e-6)
    }

    @Test fun queueItemsUpdatedEmitsItemsChanged() = runTest {
        val repository = ready().repository
        val changed = mutableListOf<String>()
        backgroundScope.launch { repository.itemsChanged.collect { changed += it } }
        runCurrent()
        event("queue_items_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"items\":6", "\"items\":7"))
        assertEquals(listOf("living"), changed)
        assertEquals(7, repository.queues.value.getValue("living").itemCount)
    }

    @Test fun unreadableItemsUpdatedStillEmitsItemsChanged() = runTest {
        val repository = ready().repository
        val changed = mutableListOf<String>()
        backgroundScope.launch { repository.itemsChanged.collect { changed += it } }
        runCurrent()
        event("queue_items_updated", "living", "42")
        assertEquals(listOf("living"), changed)
        assertEquals(2, allCalls())
    }

    @Test fun itemsPagesWithOffsetAndLimit() = runTest {
        val repository = ready().repository
        val items = repository.items("living", offset = 500, limit = 250)
        assertEquals(6, items.size)
        assertEquals("qi-2", items[1].queueItemId)
        repository.items("living", offset = 0)
        assertEquals(
            listOf(
                args { put("queue_id", "living"); put("offset", 500); put("limit", 250) },
                args { put("queue_id", "living"); put("offset", 0); put("limit", 500) },
            ),
            sent.map { it.second },
        )
    }

    @Test fun commandsSendTheReferenceNamesAndArguments() = runTest {
        val repository = ready().repository
        val cases: List<Triple<suspend () -> Unit, String, JsonObject>> = listOf(
            Triple({ repository.playPause("living") }, "player_queues/play_pause", args { put("queue_id", "living") }),
            Triple({ repository.next("living") }, "player_queues/next", args { put("queue_id", "living") }),
            Triple({ repository.previous("living") }, "player_queues/previous", args { put("queue_id", "living") }),
            Triple(
                { repository.skip("living", -10) },
                "player_queues/skip",
                args { put("queue_id", "living"); put("seconds", -10) },
            ),
            Triple(
                { repository.seek("living", 90) },
                "player_queues/seek",
                args { put("queue_id", "living"); put("position", 90) },
            ),
            Triple(
                { repository.playIndex("living", "qi-4") },
                "player_queues/play_index",
                args { put("queue_id", "living"); put("index", "qi-4") },
            ),
            Triple(
                { repository.setShuffle("living", true) },
                "player_queues/shuffle",
                args { put("queue_id", "living"); put("shuffle_enabled", true) },
            ),
            Triple(
                { repository.setRepeat("living", RepeatMode.ONE) },
                "player_queues/repeat",
                args { put("queue_id", "living"); put("repeat_mode", "one") },
            ),
            Triple(
                { repository.moveItem("living", "qi-5", 0) },
                "player_queues/move_item",
                args { put("queue_id", "living"); put("queue_item_id", "qi-5"); put("pos_shift", 0) },
            ),
            Triple(
                { repository.moveToEnd("living", "qi-5") },
                "player_queues/move_item_end",
                args { put("queue_id", "living"); put("queue_item_id", "qi-5") },
            ),
            Triple(
                { repository.deleteItem("living", "qi-3") },
                "player_queues/delete_item",
                args { put("queue_id", "living"); put("item_id_or_index", "qi-3") },
            ),
            Triple({ repository.clear("living") }, "player_queues/clear", args { put("queue_id", "living") }),
            Triple(
                { repository.transfer("living", "kitchen") },
                "player_queues/transfer",
                args { put("source_queue_id", "living"); put("target_queue_id", "kitchen") },
            ),
        )
        cases.forEach { (action, command, expected) ->
            sent.clear()
            action()
            assertEquals(listOf(command to expected), sent.toList(), command)
        }
    }

    @Test fun failedLoadIsRetriedWhileReady() = runTest {
        var failures = 2
        server.on("player_queues/all") {
            if (failures-- > 0) Reply.Fail(999, "busy") else Reply.Ok(maJson.parseToJsonElement(queuesJson))
        }
        val repository = ready().repository
        assertEquals(emptyMap(), repository.queues.value)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, allCalls())
        advanceTimeBy(2_001); runCurrent()
        assertEquals(3, allCalls())
        assertEquals(setOf("living", "kitchen"), repository.queues.value.keys)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, allCalls())
    }

    @Test fun eventDuringRefetchIsNotLost() = runTest {
        server.on("player_queues/all") { Reply.Silent }
        val repository = ready().repository
        event("queue_added", "den", """{"queue_id":"den","display_name":"Den"}""")
        replyToLast("player_queues/all", queuesJson)
        assertEquals(setOf("living", "kitchen", "den"), repository.queues.value.keys)
    }

    @Test fun eventsAfterSignOutAreIgnored() = runTest {
        val ready = ready()
        ready.signedIn.session.signOut(); runCurrent()
        ready.signedIn.client.connect(ServerAddress.parse("https://music.example.com")!!); runCurrent()
        event("queue_added", "den", """{"queue_id":"den","display_name":"Den"}""")
        assertEquals(emptyMap(), ready.repository.queues.value)
    }

    @Test fun clearsWhenSignedOut() = runTest {
        val ready = ready()
        ready.signedIn.session.signOut(); runCurrent()
        assertEquals(emptyMap(), ready.repository.queues.value)
    }

    private suspend fun TestScope.replyToLast(command: String, resultJson: String) {
        val messageId = server.received.last { it["command"]?.jsonPrimitive?.content == command }
            .getValue("message_id").jsonPrimitive.content
        server.push("""{"message_id":"$messageId","result":$resultJson}""")
        runCurrent()
    }

    private fun args(build: JsonObjectBuilder.() -> Unit) = buildJsonObject(build)

    private companion object {
        val COMMANDS = listOf(
            "play_pause", "next", "previous", "skip", "seek", "play_index", "shuffle", "repeat",
            "move_item", "move_item_end", "delete_item", "clear", "transfer",
        ).map { "player_queues/$it" }
    }
}
