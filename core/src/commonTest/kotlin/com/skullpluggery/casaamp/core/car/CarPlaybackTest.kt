package com.skullpluggery.casaamp.core.car

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OWN = """{"player_id":"own","name":"This device","available":true,"enabled":true,"type":"player","provider":"sendspin",
    "supported_features":["set_members"],"active_source":"own","hide_in_ui":true}"""
private const val OWN_AWAY = """{"player_id":"own","name":"This device","available":false,"enabled":true,"type":"player"}"""
private const val OWN_FOLLOWING = """{"player_id":"own","name":"This device","available":true,"enabled":true,"type":"player","synced_to":"living"}"""

private val OWN_QUEUE = Fixtures.PLAYING_QUEUE.replace("\"queue_id\":\"living\"", "\"queue_id\":\"own\"").replace("\"state\":\"playing\"", "\"state\":\"paused\"")

private val playlist = CarNode.Page(MediaType.PLAYLIST, "8", "library", "library://playlist/8", "Late Drives")
private val artist = CarNode.Page(MediaType.ARTIST, "5", "library", "library://artist/5", "The Lanterns")

@OptIn(ExperimentalCoroutinesApi::class)
class CarPlaybackTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private val troubles = mutableListOf<CarTrouble>()
    private var players = "[${Fixtures.LIVING_ROOM},${Fixtures.KITCHEN},$OWN]"
    private var queues = Fixtures.QUEUES
    private val soundsHere = MutableStateFlow(true)

    init {
        reply("players/all") { players }
        reply("player_queues/all") { queues }
        reply("music/recommendations") { Fixtures.RECOMMENDATIONS }
        reply("music/recommendations/items") { "[]" }
        reply("music/search") { Fixtures.SEARCH }
        server.on("time") { Reply.Ok(JsonPrimitive(1_700_000_010.5)) }
        (listOf("play_media", "resume", "pause", "next", "shuffle").map { "player_queues/$it" } + listOf("set_members", "play", "pause").map { "players/cmd/$it" }).forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
    }

    private fun reply(command: String, json: (JsonObject?) -> String) = server.on(command) { Reply.Ok(maJson.parseToJsonElement(json(it))) }

    private class Stack(val car: CarPlayback, val speaker: SelectedSpeaker, val session: MaSession, val preferences: Preferences)

    private suspend fun TestScope.stack(settings: MapSettings = MapSettings("own_player_id" to "own")): Stack {
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val players = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val preferences = Preferences(settings)
        val speaker = SelectedSpeaker(players, queues, clock, signedIn.session, settings, preferences, backgroundScope)
        val library = LibraryRepository(signedIn.client, StandardTestDispatcher(testScheduler))
        val catalog = CarCatalog(library, HomeRows(signedIn.client, decoding = StandardTestDispatcher(testScheduler)), { ProviderNames.NONE }) { preferences.accounts.of(signedIn.session.accountId) }
        val car = CarPlayback(signedIn.session, players, speaker, catalog, signedIn.client::verify, soundsHere, backgroundScope)
        car.troubles.onEach(troubles::add).launchIn(backgroundScope)
        runCurrent()
        speaker.select("living")
        runCurrent()
        return Stack(car, speaker, signedIn.session, preferences)
    }

    private fun commands() = sent.map { it.first }
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private val played: JsonObject get() = sent.single { it.first == "player_queues/play_media" }.second!!

    @Test fun whatIsChosenPlaysHereAndTheSelectionStays() = runTest {
        val stack = stack()
        stack.car.start(CarAsk.Item(CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain")), alone = true)
        runCurrent()
        assertEquals("own", played.text("queue_id"))
        assertEquals("play", played.text("option"))
        assertEquals("living", stack.speaker.selected.value?.playerId)
        assertEquals(emptyList(), troubles)
    }

    @Test fun aTrackOfAListPlaysTheListFromThere() = runTest {
        stack().car.start(CarAsk.Item(CarNode.Play("library://track/103", MediaType.TRACK, "Track 3", page = playlist)), alone = true)
        runCurrent()
        assertEquals(listOf("library://playlist/8", "library://track/103", "replace"), listOf("media", "start_item", "option").map { played.text(it) })
    }

    @Test fun aPopularTrackPlaysTheOnesBelowIt() = runTest {
        reply("music/artists/top_tracks") { "[${(1..3).joinToString(",") { Fixtures.playlistTrack(it) }}]" }
        stack().car.start(CarAsk.Item(CarNode.Play("library://track/102", MediaType.TRACK, "Track 2", page = artist)), alone = true)
        runCurrent()
        assertEquals(listOf("library://track/102", "library://track/103"), played.getValue("media").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("own", played.text("queue_id"))
    }

    @Test fun inAGroupThisDeviceLeavesBeforeItPlays() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        stack().car.start(CarAsk.Item(CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain")), alone = true)
        runCurrent()
        assertEquals(listOf("players/cmd/set_members"), commands(), "nothing plays while the others would hear it")
        server.push("""{"event":"player_updated","object_id":"own","data":$OWN}""")
        runCurrent()
        assertEquals("own", played.text("queue_id"))
    }

    @Test fun aGroupThatDoesNotLetGoPlaysNothing() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        stack().car.start(CarAsk.Item(CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain")), alone = true)
        advanceTimeBy(20_000)
        assertEquals(listOf("players/cmd/set_members"), commands())
        assertEquals(listOf(CarTrouble.PLAYS_WITH_OTHERS), troubles)
    }

    @Test fun inAGroupPauseOnlyLeavesAndTheRestIsRefused() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        val car = stack().car
        car.change { nextOwn() }
        runCurrent()
        car.change { toggleShuffleOwn() }
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(List(2) { CarTrouble.PLAYS_WITH_OTHERS }, troubles)
        car.pause(alone = true)
        runCurrent()
        assertEquals(listOf("players/cmd/set_members"), commands())
    }

    private val ownLeading = OWN.replace("\"hide_in_ui\"", "\"group_members\":[\"own\",\"kitchen\"],\"hide_in_ui\"")
    private val ownPlaying = OWN_QUEUE.replace("\"state\":\"paused\"", "\"state\":\"playing\"")
    private fun removed() = sent.single { it.first == "players/cmd/set_members" }.second!!.getValue("player_ids_to_remove").jsonArray.map { it.jsonPrimitive.content }

    private fun leads(queue: String) {
        players = "[$ownLeading,${Fixtures.KITCHEN}]"
        queues = "[$queue]"
    }

    private suspend fun TestScope.isAlone() {
        server.push("""{"event":"player_updated","object_id":"own","data":$OWN}""")
        runCurrent()
    }

    @Test fun aLeaderThatPausesLeavesAndTheOthersPlayOn() = runTest {
        leads(ownPlaying)
        stack().car.pause(alone = true)
        runCurrent()
        assertEquals(listOf("own"), removed())
        isAlone()
        assertEquals(listOf("players/cmd/set_members"), commands(), "the queue is the others' now")
    }

    @Test fun aLeaderThatStartsSomethingLeavesFirstAndTheOthersPlayOn() = runTest {
        leads(ownPlaying)
        stack().car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertEquals(listOf("own"), removed())
        assertEquals(listOf("players/cmd/set_members"), commands())
        isAlone()
        assertEquals("own", played.text("queue_id"))
    }

    @Test fun aLeaderOnAnOldServerStartsNothing() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_10_16.replace("2.10.16", "2.10.15")
        leads(ownPlaying)
        val car = stack().car
        car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        car.pause(alone = true)
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(List(2) { CarTrouble.PLAYS_WITH_OTHERS }, troubles)
    }

    @Test fun aPlayWhileTheGroupPlaysChangesNothing() = runTest {
        leads(ownPlaying)
        stack().car.resume(alone = true)
        runCurrent()
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        queues = "[${Fixtures.PLAYING_QUEUE}]"
        stack().car.resume(alone = true)
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(emptyList(), troubles)
    }

    private val ownIdle = OWN_QUEUE.replace("\"state\":\"paused\"", "\"state\":\"idle\"")

    @Test fun gettingIntoACarChangesNothingInASilentGroup() = runTest {
        listOf(OWN_QUEUE, ownIdle).forEach { queue ->
            leads(queue)
            val car = stack().car
            assertTrue(car.takesPlay(null, inCar = true))
            runCurrent()
            car.start(CarAsk.Spoken(" "), alone = true)
            runCurrent()
        }
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        queues = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")}]"
        stack().car.resume(alone = true)
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(List(5) { CarTrouble.PAUSED_WITH_OTHERS }, troubles)
    }

    @Test fun whatIsChosenThereTakesThisDeviceOutOfASilentGroup() = runTest {
        listOf(OWN_QUEUE to "own", ownIdle to "own").forEach { (queue, removed) ->
            sent.clear()
            leads(queue)
            stack().car.start(CarAsk.Item(playlist), alone = true)
            runCurrent()
            assertEquals(listOf(removed), removed())
            isAlone()
            assertEquals("own", played.text("queue_id"))
        }
    }

    @Test fun aGroupThatIsAboutToPlayIsLeftToIt() = runTest {
        leads(ownIdle.replace("\"extra_attributes\":{}", "\"extra_attributes\":{\"play_action_in_progress\":true}"))
        val car = stack().car
        car.resume(alone = true)
        runCurrent()
        assertEquals(emptyList(), troubles, "it plays in a moment")
        car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(listOf(CarTrouble.PLAYS_WITH_OTHERS), troubles)
    }

    @Test fun outsideACarTheGroupStays() = runTest {
        leads(ownPlaying)
        val car = stack().car
        car.start(CarAsk.Spoken("late drives"), alone = false)
        runCurrent()
        assertEquals("own", played.text("queue_id"))
        car.pause(alone = false)
        runCurrent()
        assertEquals(listOf("player_queues/play_media", "player_queues/pause"), commands())
    }

    @Test fun outsideACarAFollowerPlaysWithItsGroup() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_FOLLOWING]"
        stack().car.start(CarAsk.Item(playlist), alone = false)
        runCurrent()
        assertEquals("living", played.text("queue_id"))
        assertEquals(1, sent.size)
    }

    @Test fun aPlayWhileMusicPlaysIsNoPause() = runTest {
        queues = "[$ownPlaying]"
        val alone = stack().car
        assertFalse(alone.takesPlay(null, inCar = true), "for this device, which plays already")
        assertFalse(alone.takesPause(inCar = true))
        leads(ownPlaying)
        val leading = stack().car
        assertTrue(leading.takesPlay(null, inCar = true))
        runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals(emptyList(), troubles)
        assertTrue(leading.takesPause(inCar = true))
        runCurrent()
        assertEquals(listOf("own"), removed())
    }

    @Test fun aPlayRightAfterAChoiceDoesNotEndIt() = runTest {
        server.on("player_queues/play_media") { args ->
            sent += "player_queues/play_media" to args
            Reply.Silent
        }
        val car = stack().car
        listOf(true, false).forEach { inCar ->
            sent.clear()
            assertTrue(car.takesPlay(CarAsk.Item(playlist), inCar))
            assertTrue(car.takesPlay(null, inCar))
            runCurrent()
            assertTrue(car.takesPlay(null, inCar))
            runCurrent()
            assertEquals(listOf("player_queues/play_media"), commands())
            assertTrue(car.asked.value)
            assertTrue(car.takesPause(inCar))
            runCurrent()
            assertFalse(car.asked.value)
        }
    }

    @Test fun outsideACarAGroupIsPausedAndPlayedAsAWhole() = runTest {
        leads(ownPlaying)
        val car = stack().car
        assertFalse(car.takesPlay(null, inCar = false))
        assertFalse(car.takesPause(inCar = false))
    }

    @Test fun thisDeviceIsWantedUntilItSounds() = runTest {
        soundsHere.value = false
        val car = stack().car
        car.start(CarAsk.Item(playlist), alone = true)
        advanceTimeBy(5_000)
        assertEquals("own", played.text("queue_id"))
        assertTrue(car.asked.value, "the server has answered, but nothing is heard yet")
        soundsHere.value = true
        runCurrent()
        assertFalse(car.asked.value)
        soundsHere.value = false
        car.start(CarAsk.Item(playlist), alone = true)
        advanceTimeBy(10_001)
        assertFalse(car.asked.value, "it does not wait for ever")
    }

    @Test fun withoutThisDeviceNothingPlaysAnywhere() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_AWAY]"
        val car = stack().car
        car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertTrue(car.asked.value, "its player is wanted meanwhile")
        advanceTimeBy(10_001)
        assertEquals(listOf(CarTrouble.NOT_ON_THIS_DEVICE), troubles)
        assertEquals(emptyList(), commands())
        assertFalse(car.asked.value)
    }

    @Test fun aDeviceThatComesInTimePlays() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_AWAY]"
        stack().car.start(CarAsk.Item(playlist), alone = true)
        advanceTimeBy(4_000)
        server.push("""{"event":"player_updated","object_id":"own","data":$OWN}""")
        runCurrent()
        assertEquals("own", played.text("queue_id"))
    }

    @Test fun aPauseGivesUpWhatWasNotHeardYet() = runTest {
        players = "[${Fixtures.LIVING_ROOM},$OWN_AWAY]"
        val car = stack().car
        car.start(CarAsk.Item(playlist), alone = true)
        advanceTimeBy(1_000)
        car.pause(alone = true)
        runCurrent()
        assertFalse(car.asked.value)
        car.start(CarAsk.Item(playlist), alone = true)
        car.pause(alone = true)
        runCurrent()
        assertFalse(car.asked.value, "given up before it began")
        server.push("""{"event":"player_updated","object_id":"own","data":$OWN}""")
        advanceTimeBy(20_000)
        assertEquals(emptyList(), commands())
        assertEquals(emptyList(), troubles)
    }

    @Test fun switchedOffAsASpeakerItSaysSoAtOnce() = runTest {
        stack(MapSettings("own_player_id" to "own", "use_as_speaker" to false)).car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertEquals(listOf(CarTrouble.NOT_ON_THIS_DEVICE), troubles)
    }

    @Test fun whatIsOnItsWayShowsUntilTheServerAnswers() = runTest {
        server.on("player_queues/play_media") { Reply.Silent }
        val car = stack().car
        val track = CarNode.Play("library://track/1", MediaType.TRACK, "Neon Rain")
        car.start(CarAsk.Item(track), alone = true)
        runCurrent()
        assertEquals(track, car.starting.value)
        car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertNull(car.starting.value)
        assertTrue(car.asked.value)
        assertEquals(emptyList(), troubles, "the first one was given up, it did not fail")
    }

    @Test fun spokenWordsAreSearchedFor() = runTest {
        val car = stack().car
        car.start(CarAsk.Spoken("late drives"), alone = true)
        runCurrent()
        assertEquals("library://playlist/8", played.text("media"))
        reply("music/search") { "{}" }
        car.start(CarAsk.Spoken("nothing like it"), alone = true)
        runCurrent()
        assertEquals(listOf(CarTrouble.NOTHING_FOUND), troubles)
    }

    @Test fun withoutWordsTheLastQueueGoesOn() = runTest {
        queues = "[$OWN_QUEUE]"
        stack().car.start(CarAsk.Spoken(" "), alone = true)
        runCurrent()
        assertEquals(listOf("player_queues/resume"), commands())
        assertEquals("own", sent.single().second!!.text("queue_id"))
    }

    @Test fun whatPlaysAlreadyIsNotStartedAgain() = runTest {
        queues = "[${OWN_QUEUE.replace("\"state\":\"paused\"", "\"state\":\"playing\"")}]"
        stack().car.start(CarAsk.Spoken(""), alone = true)
        runCurrent()
        assertEquals(emptyList(), commands())
    }

    @Test fun withoutAQueueTheFirstOfHomePlays() = runTest {
        reply("music/recommendations/items") { args -> if (args!!.text("item_id") == "made_for_you") "[${Fixtures.PLAYLIST_SUMMARY}]" else "[]" }
        stack().car.resume(alone = true)
        runCurrent()
        assertEquals("library://playlist/8" to "own", played.text("media") to played.text("queue_id"))
    }

    @Test fun signedOutSaysSo() = runTest {
        val stack = stack()
        stack.session.signOut()
        assertEquals(CarTrouble.SIGNED_OUT, assertFailsWith<CarTroubleException> { stack.car.children(CarNode.Home) }.trouble)
        assertEquals(carTabs, stack.car.children(CarNode.Root).map { it.node }, "the tabs need no server")
        stack.car.start(CarAsk.Item(playlist), alone = true)
        runCurrent()
        assertEquals(listOf(CarTrouble.SIGNED_OUT), troubles)
    }

    @Test fun aCarIsToldWhenTheLocalNetworkIsWhatIsMissing() = runTest {
        val stack = stack()
        server.localNetworkDenied = true
        server.drop()
        runCurrent()
        assertEquals(CarTrouble.LOCAL_NETWORK_WANTED, assertFailsWith<CarTroubleException> { stack.car.children(CarNode.Library) }.trouble)
    }

    @Test fun withoutAConnectionTheWaitEnds() = runTest {
        val stack = stack()
        server.refuse = true
        server.drop()
        runCurrent()
        val before = currentTime
        assertEquals(CarTrouble.NOT_CONNECTED, assertFailsWith<CarTroubleException> { stack.car.children(CarNode.Library) }.trouble)
        assertTrue(currentTime - before < 10_000)
    }

    @Test fun aRefusalIsNotEmpty() = runTest {
        val car = stack().car
        server.on("music/playlists/library_items") { Reply.Fail(999, "no") }
        assertEquals(CarTrouble.FAILED, assertFailsWith<CarTroubleException> { car.children(CarNode.Kind(LibraryKind.PLAYLISTS)) }.trouble)
    }

    @Test fun homeHasItsShelvesInOneListAndDropsAFailedOne() = runTest {
        server.on("music/recommendations/items") { args ->
            if (args!!.text("item_id") == "recently_played") Reply.Ok(maJson.parseToJsonElement("[${Fixtures.ALBUM_SUMMARY},${Fixtures.playlistTrack(1)}]")) else Reply.Fail(1, "no")
        }
        val items = stack().car.children(CarNode.Home)
        assertEquals(listOf("Midnight Avenue", "Track 1"), items.map { it.title })
        assertEquals(setOf<CarSection?>(CarSection.Named("Recently played")), items.map { it.section }.toSet())
        assertEquals(listOf(true, false), items.map { it.isTile })
        assertIs<CarNode.Page>(items[0].node)
        assertNull(assertIs<CarNode.Play>(items[1].node).page)
    }

    @Test fun theLibraryLeavesOutWhatTheUserHidOnTheServer() = runTest {
        reply("auth/me") { """{"preferences":{"sidebar.menu":{"hidden":["audiobooks"]}}}""" }
        val kinds = stack().car.children(CarNode.Library).map { assertIs<CarNode.Kind>(it.node).kind }
        assertEquals(listOf(LibraryKind.PLAYLISTS, LibraryKind.ALBUMS, LibraryKind.ARTISTS, LibraryKind.RADIO, LibraryKind.PODCASTS), kinds)
    }

    @Test fun aLongListEndsWithTheWayToTheRest() = runTest {
        val asked = mutableListOf<JsonObject>()
        reply("music/albums/library_items") { args ->
            asked += args!!
            val count = if (args.text("offset") == "0") CAR_LIST_LENGTH else 3
            List(count) { Fixtures.ALBUM_SUMMARY.replace("library://album/21", "library://album/${args.text("offset")}-$it") }.toString()
        }
        val stack = stack()
        stack.preferences.accounts.update(stack.session.accountId) { it.withSort(SortSection.LIBRARY_ALBUMS, SortOrder.RECENTLY_ADDED) }
        val first = stack.car.children(CarNode.Kind(LibraryKind.ALBUMS))
        assertEquals(CAR_LIST_LENGTH + 1, first.size)
        assertEquals(CarItem(CarNode.Kind(LibraryKind.ALBUMS, from = 100)), first.last())
        assertEquals(3, stack.car.children(first.last().node as CarNode.Folder).size)
        assertEquals(listOf("0", "100"), asked.map { it.text("offset") })
        assertEquals("timestamp_added_desc", asked.first().text("order_by"), "in the order the app shows")
    }

    @Test fun aLongPlaylistIsCutTheSameWayAndItsTracksKnowIt() = runTest {
        reply("music/playlists/playlist_tracks") { "[${(1..250).joinToString(",") { Fixtures.playlistTrack(it) }}]" }
        val car = stack().car
        val first = car.children(playlist)
        assertEquals(playlist.copy(from = 100), first.last().node)
        val rest = car.children(playlist.copy(from = 200))
        assertEquals(50, rest.size)
        assertEquals(playlist, assertIs<CarNode.Play>(rest.last().node).page)
    }

    @Test fun anArtistHasPopularTracksThenReleases() = runTest {
        reply("music/artists/top_tracks") { "[${Fixtures.playlistTrack(1)}]" }
        reply("music/artists/artist_albums") { "[${Fixtures.ALBUM_SUMMARY}]" }
        reply("music/artists/get") { Fixtures.ARTIST_SUMMARY }
        val items = stack().car.children(artist)
        assertEquals(listOf<CarSection?>(CarSection.Of(CarGroup.POPULAR), CarSection.Of(CarGroup.ALBUMS)), items.map { it.section })
        assertEquals(artist, assertIs<CarNode.Play>(items.first().node).page)
    }

    @Test fun anArtistsPopularTracksKeepTheServersOrder() = runTest {
        reply("music/artists/top_tracks") { "[${listOf(3, 1, 2).joinToString(",") { Fixtures.playlistTrack(it) }}]" }
        reply("music/artists/artist_albums") { "[]" }
        reply("music/artists/get") { Fixtures.ARTIST_SUMMARY }
        val popular = stack().car.children(artist).filter { it.section == CarSection.Of(CarGroup.POPULAR) }
        assertEquals(listOf(103, 101, 102).map { "library://track/$it" }, popular.map { assertIs<CarNode.Play>(it.node).uri })
    }

    @Test fun aSearchIsGroupedAsInTheApp() = runTest {
        val items = stack().car.search("night")
        assertEquals(
            listOf(CarGroup.ARTISTS, CarGroup.ALBUMS, CarGroup.TRACKS, CarGroup.PLAYLISTS, CarGroup.RADIO),
            items.map { assertIs<CarSection.Of>(it.section).group }.distinct(),
        )
    }
}
