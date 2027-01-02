package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.Membership.FIXED
import com.skullpluggery.casaamp.core.playback.Membership.IN
import com.skullpluggery.casaamp.core.playback.Membership.JOINING
import com.skullpluggery.casaamp.core.playback.Membership.LEAVING
import com.skullpluggery.casaamp.core.playback.Membership.OUT
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val LIVING = Player("living", provider = "airplay", name = "Living Room", canGroupWith = listOf("kitchen", "den"), supportedFeatures = listOf("set_members"))
private val KITCHEN = Player("kitchen", provider = "airplay", name = "Kitchen", canGroupWith = listOf("living", "den"), supportedFeatures = listOf("set_members"))
private val DEN = Player("den", provider = "airplay", name = "Den", canGroupWith = listOf("living", "kitchen"), supportedFeatures = listOf("set_members"))
private val PATIO = Player("patio", provider = "sonos", name = "Patio")

private val LIVING_WITH_KITCHEN = LIVING.copy(groupMembers = listOf("living", "kitchen"))
private val KITCHEN_ALONG = KITCHEN.copy(syncedTo = "living", canGroupWith = emptyList())

@OptIn(ExperimentalCoroutinesApi::class)
class SpeakerGroupTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<JsonObject>()
    private var answer: Reply = Reply.Ok(null)
    private var clearAnswer: Reply = Reply.Ok(null)
    private val commands = mutableListOf<String>()
    private lateinit var session: MaSession

    private suspend fun TestScope.speaker(vararg players: Player, selected: String = "living", ownId: String? = null): SelectedSpeaker {
        server.on("players/all") { Reply.Ok(JsonArray(players.map { maJson.encodeToJsonElement(Player.serializer(), it) })) }
        server.on("player_queues/all") { Reply.Ok(JsonArray(emptyList())) }
        server.on("time") { Reply.Ok(JsonPrimitive(0.0)) }
        server.on("players/cmd/set_members") { args ->
            sent += args!!
            commands += "set_members"
            answer
        }
        server.on("players/sleep_timer/clear") { args ->
            commands += "clear ${args!!.getValue("player_id").jsonPrimitive.content}"
            clearAnswer
        }
        val signedIn = signedIn(server)
        session = signedIn.session
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val repository = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val settings = MapSettings(*listOfNotNull("selected_player" to selected, ownId?.let { "own_player_id" to it }).toTypedArray())
        return SelectedSpeaker(repository, queues, clock, signedIn.session, settings, Preferences(settings), backgroundScope).also { runCurrent() }
    }

    private suspend fun TestScope.update(player: Player) {
        val data = maJson.encodeToJsonElement(Player.serializer(), player)
        server.push("""{"event":"player_updated","object_id":"${player.playerId}","data":$data}""")
        runCurrent()
    }

    private fun TestScope.toggle(speaker: SelectedSpeaker, playerId: String): Deferred<Result<Unit>> =
        press(speaker, speaker.group.value!!.leader.playerId, speaker.choice(playerId))

    private fun TestScope.press(speaker: SelectedSpeaker, leaderId: String, choice: GroupChoice): Deferred<Result<Unit>> =
        async { runCatching { speaker.toggleGroup(leaderId, choice) } }.also { runCurrent() }

    private fun SelectedSpeaker.choice(playerId: String) = group.value!!.choices.single { it.player.playerId == playerId }

    private fun SelectedSpeaker.choices() = group.value?.choices.orEmpty().associate { it.player.playerId to it.membership }

    private fun JsonObject.ids(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }
    private fun changesSent() =
        sent.map { Triple(it.getValue("target_player").jsonPrimitive.content, it.ids("player_ids_to_add"), it.ids("player_ids_to_remove")) }

    @Test fun offersTheSpeakersTheSelectedOneCanGroupWith() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN, PATIO)
        assertEquals("living", speaker.group.value?.leader?.playerId)
        assertEquals(mapOf("den" to OUT, "kitchen" to OUT), speaker.choices())
    }

    @Test fun thisDeviceIsGroupedOnlyWhileAnotherAvailableSpeakerPlaysAlong() = runTest {
        val speaker = speaker(LIVING, KITCHEN, ownId = "kitchen")
        assertFalse(speaker.ownGrouped.value)
        update(LIVING_WITH_KITCHEN); update(KITCHEN_ALONG)
        assertTrue(speaker.ownGrouped.value)
        update(LIVING_WITH_KITCHEN.copy(available = false))
        advanceTimeBy(2_001)
        assertFalse(speaker.ownGrouped.value)
    }

    @Test fun aMomentAloneWhileTheLeaderChangesIsNotLeavingTheGroup() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN, ownId = "kitchen")
        update(LIVING.copy(groupMembers = listOf("living", "kitchen", "den"))); update(KITCHEN_ALONG); update(DEN.copy(syncedTo = "living"))
        assertTrue(speaker.ownGrouped.value)
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch { speaker.ownGrouped.collect { seen += it } }
        update(LIVING); update(KITCHEN); update(DEN)
        advanceTimeBy(1_500)
        update(DEN.copy(groupMembers = listOf("den", "kitchen"))); update(KITCHEN.copy(syncedTo = "den"))
        advanceTimeBy(10_000)
        assertEquals(listOf(true), seen)
    }

    @Test fun onlyMusicAskedForOnThisDeviceThatItPlaysTooCounts() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN, KITCHEN_ALONG, DEN, ownId = "kitchen")
        listOf("players/cmd/play", "players/cmd/play_pause", "player_queues/play_media").forEach { server.on(it) { Reply.Ok(null) } }
        assertTrue(speaker.selectedPlaysHere.value)
        speaker.resumeOwn()
        speaker.playMedia(listOf("library://track/1"), PlayOption.ADD)
        assertEquals(0, speaker.playsAskedHere.value)
        speaker.playPause()
        speaker.playOwn()
        speaker.playMedia(listOf("library://track/1"), PlayOption.PLAY)
        assertEquals(3, speaker.playsAskedHere.value)
        update(LIVING_WITH_KITCHEN.copy(playbackState = PlaybackState.PLAYING))
        speaker.playPause()
        assertEquals(3, speaker.playsAskedHere.value)
        speaker.select("den"); runCurrent()
        assertFalse(speaker.selectedPlaysHere.value)
        speaker.playPause()
        assertEquals(3, speaker.playsAskedHere.value)
    }

    @Test fun aLeaderPlaysWithItsMembersAndAGroupPlayerIsNoSpeakerItself() {
        val all = listOf(LIVING_WITH_KITCHEN, KITCHEN_ALONG, DEN)
        assertTrue(playsWithOthers("living", all))
        assertFalse(playsWithOthers("den", all))
        assertFalse(playsWithOthers("gone", all))
        assertFalse(playsWithOthers(null, all))
        val group = Player("group", type = "group", groupMembers = listOf("den"))
        val member = DEN.copy(activeGroup = "group")
        assertFalse(playsWithOthers("den", listOf(group, member)))
        assertTrue(playsWithOthers("den", listOf(group.copy(groupMembers = listOf("den", "patio")), member, PATIO)))
    }

    @Test fun aProviderIdOffersAllItsSpeakers() = runTest {
        val speaker = speaker(LIVING.copy(canGroupWith = listOf("sonos")), KITCHEN, PATIO)
        assertEquals(mapOf("patio" to OUT), speaker.choices())
    }

    @Test fun noGroupWhenNoneCanJoinOrTheServerWouldRefuse() = runTest {
        val speaker = speaker(LIVING, PATIO, KITCHEN.copy(available = false), selected = "patio")
        assertNull(speaker.group.value)
        speaker.select("living"); runCurrent()
        assertNull(speaker.group.value)
        update(KITCHEN)
        assertEquals(mapOf("kitchen" to OUT), speaker.choices())
        update(LIVING.copy(supportedFeatures = emptyList()))
        assertNull(speaker.group.value)
    }

    @Test fun hiddenAndPrivateSpeakersAreNotOfferedButThisDeviceIs() = runTest {
        val hidden = KITCHEN.copy(hideInUi = true)
        val web = DEN.copy(private = true)
        val speaker = speaker(LIVING, hidden, web)
        assertNull(speaker.group.value)
        speaker.setOwnPlayerId("den"); runCurrent()
        assertEquals(mapOf("den" to OUT), speaker.choices())
    }

    @Test fun aHiddenSpeakerThatPlaysAlongCanBeTakenOut() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN, KITCHEN_ALONG.copy(hideInUi = true), DEN)
        assertEquals(mapOf("den" to OUT, "kitchen" to IN), speaker.choices())
    }

    @Test fun aMemberShowsAndChangesItsLeadersGroup() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN, KITCHEN_ALONG, DEN, selected = "kitchen")
        assertEquals("living", speaker.group.value?.leader?.playerId)
        assertEquals(mapOf("den" to OUT, "kitchen" to IN), speaker.choices())
        toggle(speaker, "den")
        toggle(speaker, "kitchen")
        assertEquals(
            listOf(
                Triple("living", listOf("den"), emptyList()),
                Triple("living", emptyList(), listOf("kitchen")),
            ),
            changesSent(),
        )
    }

    @Test fun aMemberOfAGroupPlayerChangesThatGroupPlayer() = runTest {
        val downstairs = Player("downstairs", type = "group", name = "Downstairs", groupMembers = listOf("living", "kitchen"),
            staticGroupMembers = listOf("living"), canGroupWith = listOf("living", "kitchen", "den"), supportedFeatures = listOf("set_members"))
        val speaker = speaker(
            downstairs, LIVING_WITH_KITCHEN.copy(activeGroup = "downstairs"), KITCHEN_ALONG.copy(activeGroup = "downstairs"), DEN,
            selected = "kitchen",
        )
        assertEquals("downstairs", speaker.group.value?.leader?.playerId)
        assertEquals(mapOf("den" to OUT, "kitchen" to IN, "living" to FIXED), speaker.choices())
        toggle(speaker, "living")
        assertTrue(sent.isEmpty())
        assertEquals(SpeakerStatus.Grouped("Downstairs"), speaker.speakerRows.value.single { it.player.playerId == "living" }.status)
        assertEquals(2, speaker.speakerRows.value.single { it.player.playerId == "downstairs" }.followerCount)
    }

    @Test fun joiningIsPendingUntilTheGroupShowsIt() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN)
        val change = toggle(speaker, "kitchen")
        assertEquals(listOf(Triple("living", listOf("kitchen"), emptyList<String>())), changesSent())
        assertEquals(mapOf("den" to OUT, "kitchen" to JOINING), speaker.choices())
        update(KITCHEN_ALONG)
        assertEquals(JOINING, speaker.choices()["kitchen"])
        update(LIVING_WITH_KITCHEN)
        assertTrue(change.await().isSuccess)
        runCurrent()
        assertEquals(mapOf("den" to OUT, "kitchen" to IN), speaker.choices())
        assertEquals(1, speaker.speakerRows.value.single { it.selected }.followerCount)
    }

    @Test fun leavingIsPendingUntilTheGroupShowsIt() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN, KITCHEN_ALONG)
        val change = toggle(speaker, "kitchen")
        assertEquals(LEAVING, speaker.choices()["kitchen"])
        update(LIVING)
        assertTrue(change.await().isSuccess)
        runCurrent()
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun aSpeakerThatJoinsLosesItsOwnSleepTimerFirst() = runTest {
        val speaker = speaker(LIVING, KITCHEN.copy(sleepTimerExpiresAt = 1_800.0), DEN)
        toggle(speaker, "kitchen")
        toggle(speaker, "den")
        assertEquals(listOf("clear kitchen", "set_members", "set_members"), commands)
    }

    @Test fun aSpeakerJoinsAlsoWhenTheServerKeepsItsSleepTimer() = runTest {
        clearAnswer = Reply.Fail(3, "no")
        toggle(speaker(LIVING, KITCHEN.copy(sleepTimerExpiresAt = 1_800.0)), "kitchen")
        assertEquals(listOf("clear kitchen", "set_members"), commands)
    }

    @Test fun aGroupShowsTheFirstTimerToEndWhoeverHoldsIt() = runTest {
        val along = KITCHEN_ALONG.copy(sleepTimerExpiresAt = 1_200.0)
        listOf("living", "kitchen").forEach { selected ->
            assertEquals(SleepTimer.Minutes(20), speaker(LIVING_WITH_KITCHEN, along, selected = selected).sleepTimer.value)
        }
        assertEquals(SleepTimer.Minutes(10), speaker(LIVING_WITH_KITCHEN.copy(sleepTimerExpiresAt = 600.0), along).sleepTimer.value)
        assertEquals(SleepTimer.Off, speaker(LIVING, KITCHEN.copy(sleepTimerExpiresAt = 1_200.0)).sleepTimer.value)
    }

    @Test fun aMembersTimerIsClearedWhileItPlaysAloneForAMoment() = runTest {
        val along = KITCHEN_ALONG.copy(sleepTimerExpiresAt = 1_200.0)
        val speaker = speaker(LIVING_WITH_KITCHEN, along, selected = "kitchen")
        val pressed = backgroundScope.async { runCatching { speaker.setSleepTimer(SleepTimer.Off) } }
        runCurrent()
        speaker.setSleepTimer(SleepTimer.Off)
        assertEquals(listOf("set_members"), commands)

        update(LIVING)
        assertEquals(listOf("set_members"), commands)
        update(KITCHEN.copy(sleepTimerExpiresAt = 1_200.0))
        assertEquals(listOf("set_members", "clear kitchen", "set_members"), commands)
        assertEquals(listOf(emptyList<String>() to listOf("kitchen"), listOf("kitchen") to emptyList()), sent.map { it.ids("player_ids_to_add") to it.ids("player_ids_to_remove") })

        update(LIVING_WITH_KITCHEN)
        update(KITCHEN_ALONG)
        assertTrue(pressed.await().isSuccess)
        assertEquals(SleepTimer.Off, speaker.sleepTimer.value)
    }

    @Test fun aSecondPressWhilePendingSendsNothing() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN)
        toggle(speaker, "kitchen")
        toggle(speaker, "kitchen")
        toggle(speaker, "den")
        assertEquals(listOf(listOf("kitchen"), listOf("den")), changesSent().map { it.second })
        assertEquals(mapOf("den" to JOINING, "kitchen" to JOINING), speaker.choices())
    }

    @Test fun aRefusedChangeIsPutBackAndFails() = runTest {
        answer = Reply.Fail(9, "no grouping")
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        assertEquals(9, assertIs<MaException>(change.await().exceptionOrNull()).errorCode)
        runCurrent()
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun aChangeThatNeverShowsIsPutBackAndFailsAfterTenSeconds() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        advanceTimeBy(9_900); runCurrent()
        assertEquals(JOINING, speaker.choices()["kitchen"])
        advanceTimeBy(200); runCurrent()
        assertIs<MaException>(change.await().exceptionOrNull())
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun noGroupWhileItsLeaderIsUnavailable() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN.copy(available = false), KITCHEN_ALONG, DEN)
        assertNull(speaker.group.value)
        speaker.select("kitchen"); runCurrent()
        assertNull(speaker.group.value)
        update(LIVING_WITH_KITCHEN)
        assertEquals(mapOf("den" to OUT, "kitchen" to IN), speaker.choices())
    }

    @Test fun anotherDevicesPrivatePlayerCannotLeadAGroupButThisDeviceCan() = runTest {
        val speaker = speaker(LIVING.copy(private = true), KITCHEN)
        assertNull(speaker.group.value)
        speaker.setOwnPlayerId("living"); runCurrent()
        assertEquals(mapOf("kitchen" to OUT), speaker.choices())
    }

    @Test fun aChoiceSaysWhetherItIsThisDevice() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN.copy(private = true), ownId = "den")
        assertEquals(mapOf("den" to true, "kitchen" to false), speaker.group.value?.choices?.associate { it.player.playerId to it.isOwn })
    }

    @Test fun aRetryPressedAsTheLateConfirmationArrivesDoesNotUndoIt() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        advanceTimeBy(10_100); runCurrent()
        assertIs<MaException>(change.await().exceptionOrNull())
        val putBack = speaker.choice("kitchen")
        assertEquals(OUT, putBack.membership)
        update(LIVING_WITH_KITCHEN)
        assertEquals(IN, speaker.choices()["kitchen"])
        assertTrue(press(speaker, "living", putBack).await().isSuccess)
        assertEquals(1, sent.size)
        assertEquals(IN, speaker.choices()["kitchen"])
    }

    @Test fun aPressOnAnotherLeadersRowSendsNothing() = runTest {
        val speaker = speaker(LIVING, KITCHEN, DEN)
        val shown = speaker.choice("den")
        speaker.select("kitchen"); runCurrent()
        assertEquals(OUT, speaker.choices()["den"])
        assertTrue(press(speaker, "living", shown).await().isSuccess)
        assertTrue(sent.isEmpty())
    }

    @Test fun aSpeakerIsTakenOutOfAnotherGroup() = runTest {
        val speaker = speaker(LIVING_WITH_KITCHEN, KITCHEN_ALONG, DEN, selected = "den")
        assertEquals(SpeakerStatus.Grouped("Living Room"), speaker.choice("kitchen").status)
        val change = toggle(speaker, "kitchen")
        assertEquals(listOf(Triple("den", listOf("kitchen"), emptyList<String>())), changesSent())
        update(LIVING)
        assertEquals(JOINING, speaker.choices()["kitchen"])
        update(KITCHEN_ALONG.copy(syncedTo = "den"))
        update(DEN.copy(groupMembers = listOf("den", "kitchen")))
        assertTrue(change.await().isSuccess)
        assertEquals(IN, speaker.choices()["kitchen"])
    }

    private suspend fun TestScope.replyToSetMembers() {
        val id = server.received.last { it["command"]?.jsonPrimitive?.content == "players/cmd/set_members" }.getValue("message_id")
        server.push("""{"message_id":$id,"result":null}""")
        runCurrent()
    }

    @Test fun aChangeShownBeforeTheReplyIsDone() = runTest {
        answer = Reply.Silent
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        update(LIVING_WITH_KITCHEN)
        assertTrue(change.isCompleted)
        assertTrue(change.await().isSuccess)
        assertEquals(IN, speaker.choices()["kitchen"])
    }

    @Test fun theTenSecondsStartWithTheReply() = runTest {
        answer = Reply.Silent
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        advanceTimeBy(29_000); replyToSetMembers()
        advanceTimeBy(9_900); runCurrent()
        assertEquals(JOINING, speaker.choices()["kitchen"])
        advanceTimeBy(200); runCurrent()
        assertIs<MaException>(change.await().exceptionOrNull())
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun aReplyThatNeverComesIsAnOrdinaryFailureWhileConnected() = runTest {
        answer = Reply.Silent
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        advanceTimeBy(29_900); runCurrent()
        assertEquals(JOINING, speaker.choices()["kitchen"])
        advanceTimeBy(200); runCurrent()
        assertIs<MaException>(change.await().exceptionOrNull())
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun aChangeWithoutAConnectionSaysSo() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        server.refuse = true
        server.drop(); runCurrent()
        assertIs<NotConnectedException>(toggle(speaker, "kitchen").await().exceptionOrNull())
    }

    @Test fun aSignOutEndsAPendingChangeQuietly() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        session.signOut(); runCurrent()
        assertTrue(change.isCompleted)
        assertTrue(change.await().isSuccess)
    }

    @Test fun aSignOutBeforeTheReplyEndsTheChangeQuietly() = runTest {
        answer = Reply.Silent
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        session.signOut(); runCurrent()
        assertTrue(change.isCompleted)
        assertTrue(change.await().isSuccess)
    }

    @Test fun anotherAccountDoesNotInheritAPendingChange() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        session.leave()
        assertEquals(SignInResult.Success, session.signIn("https://music.example.com", "guest", "pw"))
        runCurrent()
        speaker.select("living"); runCurrent()
        assertTrue(change.isCompleted)
        assertTrue(change.await().isSuccess)
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun aReconnectEndsAPendingChangeQuietly() = runTest {
        val speaker = speaker(LIVING, KITCHEN)
        val change = toggle(speaker, "kitchen")
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertTrue(change.isCompleted)
        assertTrue(change.await().isSuccess)
        assertEquals(OUT, speaker.choices()["kitchen"])
    }

    @Test fun thisDeviceIsAloneOnlyWhereThatIsSure() {
        val own = Player(playerId = "own", available = true)
        val other = Player(playerId = "kitchen", available = true)
        assertTrue(playsAlone("own", listOf(own, other)))
        assertFalse(playsAlone(null, listOf(own)), "not known yet")
        assertFalse(playsAlone("own", listOf(other)), "not listed yet")
        assertFalse(playsAlone("own", listOf(own.copy(syncedTo = "hidden"))), "it follows a speaker that this user is not shown")
        assertFalse(playsAlone("own", listOf(own.copy(activeGroup = "hidden"))))
        assertFalse(playsAlone("own", listOf(own.copy(groupMembers = listOf("own", "hidden")))), "it leads one")
        assertFalse(playsAlone("own", listOf(own.copy(syncedTo = "kitchen"), other.copy(available = false))), "one that is away comes back")
    }

    @Test fun thisDeviceCountsAsAloneOnceItHasBeenForAWhile() = runTest {
        val selected = speaker(Player(playerId = "own", available = true), Player(playerId = "living", available = true), ownId = "own")
        assertFalse(selected.ownAlone.value)
        advanceTimeBy(2_100)
        assertTrue(selected.ownAlone.value)
        assertFalse(selected.ownGrouped.value)
    }
}
