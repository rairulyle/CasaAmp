package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.SignedIn
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class PlayersRepositoryTest {
    private val server = FakeMaServer()
    private var playersJson = Fixtures.PLAYERS
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    init {
        server.on("players/all") { Reply.Ok(maJson.parseToJsonElement(playersJson)) }
        listOf("volume_set", "volume_mute", "set_members", "play_pause").forEach { command ->
            server.on("players/cmd/$command") { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
    }

    private suspend fun TestScope.ready(): Pair<PlayersRepository, SignedIn> {
        val signedIn = signedIn(server)
        val repository = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        runCurrent()
        return repository to signedIn
    }

    private fun PlayersRepository.ids() = players.value.map { it.playerId }
    private fun PlayersRepository.player(id: String) = players.value.first { it.playerId == id }
    private fun allCalls() = server.received.count { it["command"]?.jsonPrimitive?.content == "players/all" }

    private suspend fun TestScope.event(name: String, objectId: String, data: String) {
        server.push("""{"event":"$name","object_id":"$objectId","data":$data}""")
        runCurrent()
    }

    @Test fun loadsPlayersWhenReady() = runTest {
        val (repository) = ready()
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1"), repository.ids())
        assertEquals(1, allCalls())
    }

    @Test fun refetchesOnEveryNewSeq() = runTest {
        val (repository) = ready()
        playersJson = "[${Fixtures.KITCHEN}]"
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(listOf("kitchen"), repository.ids())
    }

    @Test fun playerUpdatedReplacesThatPlayer() = runTest {
        val (repository) = ready()
        event("player_updated", "kitchen", Fixtures.KITCHEN.replace("\"Kitchen\"", "\"Galley\""))
        assertEquals("Galley", repository.player("kitchen").name)
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1"), repository.ids())
    }

    @Test fun playerUpdatedForAnUnknownPlayerAddsIt() = runTest {
        val (repository) = ready()
        event("player_updated", "den", """{"player_id":"den","name":"Den"}""")
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1", "den"), repository.ids())
    }

    @Test fun playerAddedAppends() = runTest {
        val (repository) = ready()
        event("player_added", "den", """{"player_id":"den","name":"Den"}""")
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1", "den"), repository.ids())
    }

    @Test fun playerRemovedDrops() = runTest {
        val (repository) = ready()
        event("player_removed", "patio", "null")
        assertEquals(listOf("living", "kitchen", "office", "web-1"), repository.ids())
    }

    @Test fun eventForUnknownShapeIsIgnored() = runTest {
        val (repository) = ready()
        val before = repository.players.value
        event("player_updated", "kitchen", "42")
        event("player_updated", "kitchen", """{"name":"no id"}""")
        event("player_added", "x", "null")
        event("queue_time_updated", "living", "12.5")
        assertEquals(before, repository.players.value)
    }

    @Test fun anUpdateThatCannotBeReadHasThePlayersReadAgain() = runTest {
        val (repository) = ready()
        playersJson = "[${Fixtures.KITCHEN.replace("\"Kitchen\"", "\"Galley\"")}]"
        event("player_updated", "kitchen", """{"name":"Galley"}""")
        assertEquals("Galley", repository.player("kitchen").name)
        assertEquals(2, allCalls())
    }

    @Test fun updatesThatCannotBeReadHaveThePlayersReadAgainOnlyNowAndThen() = runTest {
        ready()
        repeat(20) {
            event("player_updated", "kitchen", """{"name":"Galley"}""")
            advanceTimeBy(1_000)
        }
        assertEquals(2, allCalls())
        advanceTimeBy(11_000)
        assertEquals(3, allCalls(), "the last ones came after the second reading")
        advanceTimeBy(60_000)
        assertEquals(3, allCalls())
    }

    @Test fun failedLoadIsRetriedWhileReady() = runTest {
        var failures = 2
        server.on("players/all") {
            if (failures-- > 0) Reply.Fail(999, "busy") else Reply.Ok(maJson.parseToJsonElement(playersJson))
        }
        val (repository) = ready()
        assertEquals(emptyList(), repository.players.value)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(emptyList(), repository.players.value)
        advanceTimeBy(2_001); runCurrent()
        assertEquals(3, allCalls())
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1"), repository.ids())
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, allCalls())
    }

    @Test fun loadedOnceTheFirstListArrives() = runTest {
        server.on("players/all") { Reply.Silent }
        val (repository, signedIn) = ready()
        assertEquals(false, repository.loaded.value)
        replyToLast("players/all", playersJson)
        assertEquals(true, repository.loaded.value)
        server.drop(); runCurrent()
        assertEquals(true, repository.loaded.value)
        signedIn.session.signOut(); runCurrent()
        assertEquals(false, repository.loaded.value)
    }

    @Test fun eventDuringRefetchIsNotLost() = runTest {
        server.on("players/all") { Reply.Silent }
        val (repository) = ready()
        event("player_added", "den", """{"player_id":"den","name":"Den"}""")
        replyToLast("players/all", playersJson)
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1", "den"), repository.ids())
    }

    @Test fun refreshRefetches() = runTest {
        val (repository) = ready()
        playersJson = "[${Fixtures.KITCHEN},${Fixtures.WEB_PRIVATE}]"
        repository.refresh(); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(listOf("kitchen", "web-1"), repository.ids())
        event("player_removed", "kitchen", "null")
        assertEquals(listOf("web-1"), repository.ids())
    }

    @Test fun eventDuringRefreshIsNotLost() = runTest {
        val (repository) = ready()
        server.on("players/all") { Reply.Silent }
        repository.refresh(); runCurrent()
        assertEquals(2, allCalls())
        event("player_added", "den", """{"player_id":"den","name":"Den"}""")
        replyToLast("players/all", "[${Fixtures.KITCHEN}]")
        assertEquals(listOf("kitchen", "den"), repository.ids())
    }

    @Test fun failedRefreshKeepsTheListAndKeepsFollowing() = runTest {
        val (repository) = ready()
        server.on("players/all") { Reply.Fail(999, "busy") }
        repository.refresh(); runCurrent()
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1"), repository.ids())
        event("player_removed", "patio", "null")
        assertEquals(listOf("living", "kitchen", "office", "web-1"), repository.ids())
    }

    @Test fun refreshWhileSignedOutDoesNotRefetchLater() = runTest {
        val (repository, signedIn) = ready()
        signedIn.session.signOut(); runCurrent()
        repository.refresh(); runCurrent()
        signedIn.session.signIn("https://music.example.com", "dev", "pw"); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(listOf("living", "kitchen", "patio", "office", "web-1"), repository.ids())
    }

    @Test fun eventsAfterSignOutAreIgnored() = runTest {
        val (repository, signedIn) = ready()
        signedIn.session.signOut(); runCurrent()
        signedIn.client.connect(ServerAddress.parse("https://music.example.com")!!); runCurrent()
        event("player_added", "den", """{"player_id":"den","name":"Den"}""")
        assertEquals(emptyList(), repository.players.value)
    }

    @Test fun clearsWhenSignedOut() = runTest {
        val (repository, signedIn) = ready()
        signedIn.session.signOut(); runCurrent()
        assertEquals(emptyList(), repository.players.value)
    }

    @Test fun setVolumeSendsCoercedLevelAndUpdatesOptimistically() = runTest {
        val (repository) = ready()
        var levelSeenByServer: Int? = null
        server.on("players/cmd/volume_set") { args ->
            sent += "volume_set" to args
            levelSeenByServer = repository.player("kitchen").volumeLevel
            Reply.Ok(null)
        }
        repository.setVolume("kitchen", 130)
        val args = sent.single().second!!
        assertEquals("kitchen", args["player_id"]!!.jsonPrimitive.content)
        assertEquals(100, args["volume_level"]!!.jsonPrimitive.int)
        assertEquals(100, levelSeenByServer)
        assertEquals(100, repository.player("kitchen").volumeLevel)
        repository.setVolume("kitchen", -5)
        assertEquals(0, sent.last().second!!["volume_level"]!!.jsonPrimitive.int)
    }

    @Test fun failedCommandRestoresServerValue() = runTest {
        val (repository) = ready()
        server.on("players/cmd/volume_set") { Reply.Fail(11, "player command failed") }
        val error = assertFailsWith<MaException> { repository.setVolume("kitchen", 60) }
        assertEquals(11, error.errorCode)
        assertEquals(20, repository.player("kitchen").volumeLevel)
    }

    @Test fun failedVolumeCommandStillRollsBack() = runTest {
        val (repository) = ready()
        server.on("players/cmd/volume_set") { Reply.Silent }
        val failures = mutableListOf<Int>()
        listOf(45, 50).forEach { level ->
            launch {
                try {
                    repository.setVolume("kitchen", level)
                } catch (e: MaException) {
                    failures += e.errorCode
                }
            }
        }
        runCurrent()
        event("player_updated", "kitchen", kitchenAt(25))
        assertEquals(50, repository.player("kitchen").volumeLevel)

        val (first, second) = volumeCommandIds()
        failVolumeCommand(first)
        assertEquals(50, repository.player("kitchen").volumeLevel)
        failVolumeCommand(second)
        assertEquals(listOf(11, 11), failures)
        assertEquals(25, repository.player("kitchen").volumeLevel)
    }

    @Test fun serverVolumeWinsOnceCommandsHaveSettled() = runTest {
        val (repository) = ready()
        repository.setVolume("kitchen", 45)
        event("player_updated", "kitchen", kitchenAt(45))
        assertEquals(45, repository.player("kitchen").volumeLevel)
        event("player_updated", "kitchen", kitchenAt(30))
        assertEquals(30, repository.player("kitchen").volumeLevel)
    }

    private suspend fun TestScope.replyToLast(command: String, resultJson: String) {
        val messageId = server.received.last { it["command"]?.jsonPrimitive?.content == command }
            .getValue("message_id").jsonPrimitive.content
        server.push("""{"message_id":"$messageId","result":$resultJson}""")
        runCurrent()
    }

    @Test fun eventAfterTheReplyDoesNotStepBack() = runTest {
        playersJson = "[${kitchenAt(40)}]"
        val (repository) = ready()
        listOf(45, 50, 55).forEach { level -> launch { repository.setVolume("kitchen", level) } }
        runCurrent()
        assertEquals(3, volumeCommandIds().size)
        event("player_updated", "kitchen", kitchenAt(45))
        assertEquals(55, repository.player("kitchen").volumeLevel)
        event("player_updated", "kitchen", kitchenAt(50))
        assertEquals(55, repository.player("kitchen").volumeLevel)
        event("player_updated", "kitchen", kitchenAt(55))
        assertEquals(55, repository.player("kitchen").volumeLevel)
        event("player_updated", "kitchen", kitchenAt(30))
        assertEquals(30, repository.player("kitchen").volumeLevel)
    }

    @Test fun maskLiftsTwoSecondsAfterTheLastReply() = runTest {
        val (repository) = ready()
        repository.setVolume("kitchen", 50)
        advanceTimeBy(1_000)
        repository.setVolume("kitchen", 55)
        event("player_updated", "kitchen", kitchenAt(54))
        advanceTimeBy(1_900); runCurrent()
        assertEquals(55, repository.player("kitchen").volumeLevel)
        advanceTimeBy(200); runCurrent()
        assertEquals(54, repository.player("kitchen").volumeLevel)
    }

    @Test fun requestedVolumeSurvivesARefetch() = runTest {
        val (repository) = ready()
        repository.setVolume("kitchen", 55)
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertEquals(2, allCalls())
        assertEquals(55, repository.player("kitchen").volumeLevel)
        event("player_updated", "kitchen", kitchenAt(55))
        event("player_updated", "kitchen", kitchenAt(35))
        assertEquals(35, repository.player("kitchen").volumeLevel)
    }

    private fun kitchenAt(level: Int) = Fixtures.KITCHEN.replace("\"volume_level\":20", "\"volume_level\":$level")

    private fun volumeCommandIds() = server.received
        .filter { it["command"]?.jsonPrimitive?.content == "players/cmd/volume_set" }
        .map { it.getValue("message_id").jsonPrimitive.content }

    private suspend fun TestScope.failVolumeCommand(messageId: String) {
        server.push("""{"message_id":"$messageId","error_code":11,"details":"player command failed"}""")
        runCurrent()
    }

    @Test fun setMembersSendsBothLists() = runTest {
        val (repository) = ready()
        repository.setMembers("living", add = listOf("kitchen"), remove = listOf("patio"))
        repository.setMembers("living")
        val (command, args) = sent[0]
        assertEquals("set_members", command)
        assertEquals("living", args!!["target_player"]!!.jsonPrimitive.content)
        assertEquals(listOf("kitchen"), args["player_ids_to_add"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("patio"), args["player_ids_to_remove"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(emptyList(), sent[1].second!!["player_ids_to_add"]!!.jsonArray)
        assertEquals(emptyList(), sent[1].second!!["player_ids_to_remove"]!!.jsonArray)
    }

    @Test fun muteAndPlayPauseSendPlayerCommands() = runTest {
        val (repository) = ready()
        repository.setMuted("kitchen", false)
        repository.playPause("living")
        assertEquals(listOf("volume_mute", "play_pause"), sent.map { it.first })
        assertEquals(false, sent[0].second!!["muted"]!!.jsonPrimitive.content.toBooleanStrict())
        assertEquals("living", sent[1].second!!["player_id"]!!.jsonPrimitive.content)
    }

    @Test fun startingPlaybackIsWaitedForAsLongAsWithAQueue() = runTest {
        listOf("play", "play_pause", "pause", "volume_mute").forEach { server.on("players/cmd/$it") { Reply.Silent } }
        val (repository) = ready()
        suspend fun waited(command: suspend PlayersRepository.() -> Unit): Long {
            val before = currentTime
            assertFailsWith<NoReplyException> { repository.command() }
            return currentTime - before
        }
        assertEquals(75_000, waited { play("living") })
        assertEquals(75_000, waited { playPause("living") })
        assertEquals(30_000, waited { pause("living") })
        assertEquals(30_000, waited { setMuted("living", true) })
    }
}
