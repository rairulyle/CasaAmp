package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.audio.PlayingAudio
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.library.isSameItemAs
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SERVER_TIME = 1_700_000_010.5

private const val ATTIC_DISABLED = """{"player_id":"attic","name":"Attic","enabled":false}"""
private const val AIRPLAY_PROTOCOL = """{"player_id":"proto","name":"Bedroom AirPlay","type":"protocol"}"""
private const val DEN = """{"player_id":"den","name":"Den"}"""
private const val CELLAR_UNAVAILABLE = """{"player_id":"cellar","name":"Cellar","available":false}"""
private const val STUDIO_PRIVATE_SHOWN = """{"player_id":"studio","name":"Studio","private":true,"hide_in_ui":false}"""

private val LIVING_IDLE = Fixtures.LIVING_ROOM.replace("\"playback_state\":\"playing\"", "\"playback_state\":\"idle\"")
private val LIVING_LEADING_KITCHEN = Fixtures.LIVING_ROOM
    .replace("\"group_members\":[]", "\"group_members\":[\"living\",\"kitchen\"]")
    .replace("\"can_group_with\":[\"kitchen\"]", "\"can_group_with\":[\"kitchen\",\"den\"]")
private val KITCHEN_SYNCED = Fixtures.KITCHEN.replace("\"synced_to\":null", "\"synced_to\":\"living\"")

private const val BIG_QUEUE =
    """{"queue_id":"living","active":true,"items":1200,"current_index":730,"state":"playing",""" +
        """"current_item":{"queue_id":"living","queue_item_id":"b-730","name":"Item 730","duration":200}}"""

private fun bigQueueItems(offset: Int, limit: Int) =
    (offset until minOf(offset + limit, 1200)).joinToString(",", "[", "]") { index ->
        """{"queue_id":"living","queue_item_id":"b-$index","name":"Item $index","duration":200}"""
    }

private fun players(vararg json: String) = json.joinToString(",", "[", "]")

private const val CHAPTERS = """[{"position":1,"name":"One","start":0},{"position":2,"name":"Two","start":600},{"position":3,"name":"Three","start":1200}]"""

private const val DEV = "srv/dev"
private const val GUEST = "srv/guest"

private const val OWN_ID = "Zq3vT8kLm2Rx9Wb4Np6Yc1Hd7Fs5Gj0Ka8Ue3Vo2Ti5"

private const val OWN_TV = """{
    "player_id":"$OWN_ID","provider":"sendspin","type":"player","name":"Lounge TV","display_name":"Lounge TV",
    "available":true,"enabled":true,"playback_state":"idle","state":"idle","volume_level":100,"volume_muted":false,
    "group_members":[],"can_group_with":[],"synced_to":null,"active_group":null,"active_source":"$OWN_ID",
    "current_media":null,"supported_features":["volume_set","volume_mute","pause"],
    "hide_in_ui":true,"private":true,"icon":"speaker","expose_to_ha":false
}"""

private val OWN_QUEUE = Fixtures.PLAYING_QUEUE
    .replace("\"queue_id\":\"living\"", "\"queue_id\":\"$OWN_ID\"")
    .replace("Neon Rain", "Tidal Lights")

private val PLAYERS_WITH_OWN = players(Fixtures.PLAYERS.removeSurrounding("[", "]"), OWN_TV)

@OptIn(ExperimentalCoroutinesApi::class)
class SelectedSpeakerTest {
    private val server = FakeMaServer()
    private var playersJson = Fixtures.PLAYERS
    private var queuesJson = Fixtures.QUEUES
    private var itemsJson: (offset: Int, limit: Int) -> String = { _, _ -> Fixtures.QUEUE_ITEMS }
    private val settings = MapSettings()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    init {
        server.on("players/all") { Reply.Ok(maJson.parseToJsonElement(playersJson)) }
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(queuesJson)) }
        server.on("player_queues/items") { args ->
            sent += "player_queues/items" to args
            val offset = args!!["offset"]!!.jsonPrimitive.int
            val limit = args["limit"]!!.jsonPrimitive.int
            Reply.Ok(maJson.parseToJsonElement(itemsJson(offset, limit)))
        }
        COMMANDS.forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Ok(null)
            }
        }
    }

    private class Stack(
        val players: PlayersRepository,
        val queues: QueuesRepository,
        val clock: ServerClock,
        val session: MaSession,
        val speaker: SelectedSpeaker,
    )

    private suspend fun TestScope.stack(settings: MapSettings = this@SelectedSpeakerTest.settings): Stack {
        server.on("time") { Reply.Ok(JsonPrimitive(SERVER_TIME + testScheduler.currentTime / 1000.0)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) {
            testScheduler.currentTime / 1000.0
        }
        val players = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val speaker = SelectedSpeaker(players, queues, clock, signedIn.session, settings, Preferences(settings), backgroundScope)
        runCurrent()
        return Stack(players, queues, clock, signedIn.session, speaker)
    }

    private suspend fun TestScope.speaker() = stack().speaker

    private fun chosen(settings: MapSettings, accountId: String = DEV) = AccountPreferences(settings).of(accountId).speaker

    private suspend fun TestScope.event(name: String, objectId: String, data: String) {
        server.push("""{"event":"$name","object_id":"$objectId","data":$data}""")
        runCurrent()
    }

    private fun commands() = sent.map { it.first }.filterNot { it == "player_queues/items" }
    private fun sentArgs(command: String) = sent.filter { it.first == command }.map { it.second!! }
    private fun itemOffsets() = sentArgs("player_queues/items").map { it["offset"]!!.jsonPrimitive.int }
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun SelectedSpeaker.selectedId() = selected.value?.playerId
    private fun seekPositions() = sentArgs("player_queues/seek").map { it["position"]!!.jsonPrimitive.int }
    private fun volumesSent() = sentArgs("players/cmd/volume_set").map { it["volume_level"]!!.jsonPrimitive.int }
    private fun playingQueueRepeating(mode: String) =
        Fixtures.PLAYING_QUEUE.replace("\"repeat_mode\":\"all\"", "\"repeat_mode\":\"$mode\"")

    @Test fun listsOnlySelectableSpeakersSortedByName() = runTest {
        playersJson = players(Fixtures.PLAYERS.removeSurrounding("[", "]"), ATTIC_DISABLED, AIRPLAY_PROTOCOL)
        val speaker = speaker()
        assertEquals(listOf("kitchen", "living", "patio"), speaker.speakers.value.map { it.playerId })
        assertFalse(speaker.speakers.value.last().available)
    }

    @Test fun playersWithoutAudioAreNeitherListedNorSelected() = runTest {
        fun ofType(type: String) = """{"player_id":"a-$type","name":"A $type","type":"$type"}"""
        val silent = listOf("light", "display", "visualizer", "controller", "source", "unknown").map(::ofType)
        val audible = listOf("player", "multi_channel", "stereo_pair", "group").map(::ofType)
        playersJson = players(*silent.toTypedArray())
        val withoutSpeakers = stack(MapSettings("selected_player" to "a-light")).speaker
        assertEquals(emptyList(), withoutSpeakers.speakers.value)
        assertNull(withoutSpeakers.selected.value)

        playersJson = players(*silent.toTypedArray(), *audible.toTypedArray())
        val speaker = stack(MapSettings()).speaker
        assertEquals(listOf("a-group", "a-multi_channel", "a-player", "a-stereo_pair"), speaker.speakers.value.map { it.playerId })
        assertEquals("a-group", speaker.selectedId())
    }

    @Test fun aPrivatePlayerThatIsNotHiddenIsListed() = runTest {
        playersJson = players(Fixtures.PLAYERS.removeSurrounding("[", "]"), STUDIO_PRIVATE_SHOWN)
        val speaker = speaker()
        assertEquals(listOf("kitchen", "living", "patio", "studio"), speaker.speakers.value.map { it.playerId })
    }

    @Test fun defaultsToStoredThenPlayingThenFirstAvailable() = runTest {
        val stored = stack(MapSettings("selected_player" to "kitchen")).speaker
        assertEquals("kitchen", stored.selectedId())

        val playing = stack(MapSettings()).speaker
        assertEquals("living", playing.selectedId())

        val hidden = stack(MapSettings("selected_player" to "office")).speaker
        assertNull(hidden.selected.value)

        playersJson = players(LIVING_IDLE, Fixtures.KITCHEN, CELLAR_UNAVAILABLE)
        val firstAvailable = stack(MapSettings()).speaker
        assertEquals(listOf("cellar", "kitchen", "living"), firstAvailable.speakers.value.map { it.playerId })
        assertEquals("kitchen", firstAvailable.selectedId())
    }

    @Test fun selectionIsStoredAndSurvivesANewInstance() = runTest {
        val stack = stack()
        stack.speaker.select("kitchen")
        runCurrent()
        assertEquals("kitchen", stack.speaker.selectedId())
        assertEquals("kitchen", chosen(settings))

        stack.speaker.select("patio")
        stack.speaker.select("office")
        runCurrent()
        assertEquals("kitchen", stack.speaker.selectedId())
        assertEquals("kitchen", chosen(settings))

        val again = SelectedSpeaker(stack.players, stack.queues, stack.clock, stack.session, settings, Preferences(settings), backgroundScope)
        runCurrent()
        assertEquals("kitchen", again.selectedId())
    }

    @Test fun theDevicesChoiceGoesToTheActiveAccountOnce() = runTest {
        val settings = MapSettings("selected_player" to "kitchen")
        val stack = stack(settings)
        assertEquals("kitchen", chosen(settings))
        assertFalse(settings.hasKey("selected_player"))

        stack.speaker.select("living"); runCurrent()
        assertEquals("living", chosen(settings))
        settings.putString("selected_player", "kitchen")
        val again = SelectedSpeaker(stack.players, stack.queues, stack.clock, stack.session, settings, Preferences(settings), backgroundScope)
        runCurrent()
        assertEquals("living", again.selectedId())
        assertFalse(settings.hasKey("selected_player"))
    }

    @Test fun everyAccountKeepsItsOwnSpeaker() = runTest {
        val stack = stack()
        val speaker = stack.speaker
        speaker.select("kitchen"); runCurrent()

        stack.session.leave()
        assertEquals(SignInResult.Success, stack.session.signIn("https://music.example.com", "guest", "pw")); runCurrent()
        assertEquals("living", speaker.selectedId())
        assertNull(chosen(settings, GUEST))
        speaker.select("living"); runCurrent()

        assertEquals(SignInResult.Success, stack.session.use(DEV)); runCurrent()
        assertEquals("kitchen", speaker.selectedId())
        assertEquals(listOf("kitchen", "living"), listOf(DEV, GUEST).map { chosen(settings, it) })
    }

    @Test fun anotherAccountsMissingSpeakerSelectsNoOtherRoom() = runTest {
        AccountPreferences(settings).update(GUEST) { it.copy(speaker = "attic") }
        val stack = stack()
        assertEquals("living", stack.speaker.selectedId())
        stack.session.leave()
        stack.session.signIn("https://music.example.com", "guest", "pw"); runCurrent()
        assertNull(stack.speaker.selected.value)
    }

    @Test fun aChosenSpeakerThatDisappearsIsWaitedForAndCommandsGoNowhere() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, Fixtures.KITCHEN, DEN)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        event("player_removed", "kitchen", "null")
        assertNull(speaker.selected.value)
        assertNull(speaker.nowPlaying.value)
        speaker.playPause(); speaker.next(); speaker.clearQueue(); speaker.changeVolume("living", 5)
        assertFalse(speaker.playMedia(listOf("library://album/21"), PlayOption.REPLACE))
        assertEquals(emptyList(), commands())

        event("player_added", "kitchen", Fixtures.KITCHEN)
        assertEquals("kitchen", speaker.selectedId())
    }

    @Test fun anotherSpeakerCanBePickedWhileTheChosenOneIsGone() = runTest {
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        event("player_removed", "kitchen", "null")
        speaker.select("living"); runCurrent()
        assertEquals("living", speaker.selectedId())
        event("player_added", "kitchen", Fixtures.KITCHEN)
        assertEquals("living", speaker.selectedId())
    }

    @Test fun aReconnectWithoutTheChosenSpeakerDoesNotMoveToARoomThatPlays() = runTest {
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        val seen = mutableListOf<String?>()
        backgroundScope.launch { speaker.selected.collect { seen += it?.playerId } }
        playersJson = players(Fixtures.LIVING_ROOM)
        server.drop(); advanceTimeBy(20_000); runCurrent()
        speaker.playPause()
        assertEquals(emptyList(), commands())
        event("player_added", "kitchen", Fixtures.KITCHEN)
        assertEquals(listOf("kitchen", null, "kitchen"), seen)
    }

    @Test fun aDefaultSpeakerThatDisappearsIsReplacedAndTheNextOneStays() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, Fixtures.KITCHEN, DEN)
        val speaker = speaker()
        event("player_removed", "living", "null")
        assertEquals("den", speaker.selectedId())
        event("player_added", "living", Fixtures.LIVING_ROOM)
        assertEquals("den", speaker.selectedId())
        assertNull(chosen(settings))
    }

    @Test fun keepsAnUnavailableSelectedSpeakerButNowPlayingSaysSo() = runTest {
        val speaker = speaker()
        assertEquals(true, speaker.nowPlaying.value?.isPlaying)
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("\"available\":true", "\"available\":false"))
        assertEquals("living", speaker.selectedId())
        val nowPlaying = speaker.nowPlaying.value!!
        assertFalse(nowPlaying.speakerAvailable)
        assertFalse(nowPlaying.isPlaying)
    }

    @Test fun nowPlayingFromQueueItem() = runTest {
        val nowPlaying = speaker().nowPlaying.value!!
        assertEquals("Neon Rain", nowPlaying.title)
        assertEquals("The Lanterns", nowPlaying.artist)
        assertEquals("The Lanterns · Midnight Avenue", nowPlaying.subtitle)
        assertEquals(
            "https://music.example.com/imageproxy/${Fixtures.PROXY_ID}?size=512",
            nowPlaying.artUrl(ArtSize.S512),
        )
        assertEquals(215, nowPlaying.duration)
        assertEquals("living", nowPlaying.queueId)
        assertTrue(nowPlaying.hasQueue)
        assertTrue(nowPlaying.canSeek)
        assertTrue(nowPlaying.isPlaying)
    }

    @Test fun nowPlayingDoesNotReEmitOnUnrelatedPlayerChanges() = runTest {
        val speaker = speaker()
        val seen = mutableListOf<NowPlaying?>()
        backgroundScope.launch { speaker.nowPlaying.collect { seen += it } }
        runCurrent()
        event("player_updated", "kitchen", Fixtures.KITCHEN.replace("\"volume_level\":20", "\"volume_level\":25"))
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("\"volume_level\":35", "\"volume_level\":40"))
        event("queue_time_updated", "living", "41.0")
        assertEquals(1, seen.size)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true"))
        assertEquals(2, seen.size)
        assertTrue(seen.last()!!.shuffle)
    }

    @Test fun exposesTheCurrentItemsStreamDetails() = runTest {
        val speaker = speaker()
        val playing = speaker.playingNow.value?.stream!!
        assertEquals("filesystem--x", playing.details.provider)
        assertEquals(AudioFormat("flac", 96000, 24, 2), playing.details.audioFormat)
        assertEquals("living" to "living", playing.speakerId to playing.leaderId)
    }

    @Test fun aGroupedSpeakersStreamNamesItAndItsLeader() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        assertEquals("kitchen" to "living", speaker.playingNow.value?.stream?.let { it.speakerId to it.leaderId })
        assertEquals("living", speaker.playingNow.value?.stream?.queueId)
    }

    @Test fun noStreamWithoutStreamDetails() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace(Fixtures.CURRENT_ITEM, Fixtures.RADIO_ITEM)}]"
        assertNull(speaker().playingNow.value?.stream)
    }

    @Test fun streamDetailsDoNotReEmitOnUnrelatedEvents() = runTest {
        val speaker = speaker()
        val seen = mutableListOf<PlayingStream?>()
        backgroundScope.launch { speaker.playingNow.map { it?.stream }.distinctUntilChanged().collect { seen += it } }
        runCurrent()
        event("player_updated", "kitchen", Fixtures.KITCHEN.replace("\"volume_level\":20", "\"volume_level\":25"))
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("\"volume_level\":35", "\"volume_level\":40"))
        event("queue_time_updated", "living", "41.0")
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true"))
        assertEquals(1, seen.size)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"audio_format\":{", "\"audio_processing\":{},\"audio_format\":{"))
        assertEquals(2, seen.size)
        assertEquals(AudioProcessing(), seen.last()!!.details.audioProcessing)
    }

    private fun playing(index: Int, sampleRate: Int?): String {
        val item = Fixtures.CURRENT_ITEM.replace("qi-2", "qi-$index").replace("Neon Rain", "Song $index")
        val streamed = if (sampleRate == null) item.replace("\"streamdetails\":{", "\"streamdetails\":null,\"former\":{") else item.replace("96000", "$sampleRate")
        return Fixtures.PLAYING_QUEUE.replace(Fixtures.CURRENT_ITEM, streamed)
    }

    @Test fun noStateMixesTheTitleOfOneTrackWithTheQualityOfAnother() = runTest {
        val stack = stack()
        val names = MutableStateFlow(ProviderNames.NONE)
        val audio = PlayingAudio(stack.speaker.playingNow, flowOf(false), flowOf(null), names, stack.players.players, backgroundScope)
        val seen = mutableListOf<Pair<String, Int?>>()
        backgroundScope.launch { audio.track.collect { now -> now?.let { seen += it.track.title to it.quality?.format?.sampleRate } } }
        runCurrent()
        event("queue_updated", "living", playing(3, 44_100))
        event("queue_updated", "living", playing(4, null))
        names.value = ProviderNames(mapOf("filesystem--x" to "Files"), emptyMap())
        event("queue_updated", "living", playing(4, 192_000))
        assertEquals(listOf("Neon Rain" to 96_000, "Song 3" to 44_100, "Song 4" to null, "Song 4" to 192_000), seen.distinct())
    }

    @Test fun aTrackWithoutArtworkNeverShowsTheOneBeforeItsArtwork() = runTest {
        val speaker = speaker()
        val bare = playing(3, 44_100).replace(Regex("\"images\":\\[[^]]*]"), "\"images\":[]").replace(Fixtures.ALBUM_MAPPING, "null")
        event("queue_updated", "living", bare)
        assertEquals("Song 3" to null, speaker.nowPlaying.value?.let { it.title to it.artUrl(ArtSize.S1024) })
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("qi-2", "qi-3"))
        assertTrue(speaker.nowPlaying.value?.artUrl(ArtSize.S1024) != null)
    }

    @Test fun trackRefOnlyForTracks() = runTest {
        val speaker = speaker()
        val seen = mutableListOf<NowPlaying?>()
        backgroundScope.launch { speaker.nowPlaying.collect { seen += it } }
        runCurrent()
        assertEquals("2" to "library", speaker.nowPlaying.value?.trackRef)
        assertEquals(listOf(false, true, true), speaker.nowPlaying.value!!.run { listOf(isRadio, canSkip, canReorder) })
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("\"volume_level\":35", "\"volume_level\":40"))
        event("queue_time_updated", "living", "41.0")
        assertEquals(1, seen.size)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace(Fixtures.CURRENT_ITEM, Fixtures.RADIO_ITEM))
        assertNull(speaker.nowPlaying.value?.trackRef)
        val radioMedia = Fixtures.CURRENT_ITEM.replace("\"media_type\":\"track\",\"provider_mappings\"", "\"media_type\":\"radio\",\"provider_mappings\"")
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace(Fixtures.CURRENT_ITEM, radioMedia))
        assertEquals("Neon Rain", speaker.nowPlaying.value?.title)
        assertNull(speaker.nowPlaying.value?.trackRef)
        val radio = speaker.nowPlaying.value!!
        assertTrue(radio.isRadio)
        assertFalse(radio.canReorder)
        assertTrue(radio.copy(queueItemCount = 2).canSkip)
        assertFalse(radio.copy(queueItemCount = 1).canSkip)
    }

    @Test fun aPausedTrackIsATrackAndABlankTitleIsNone() = runTest {
        val speaker = speaker()
        val playing = speaker.nowPlaying.value!!
        assertTrue(playing.hasTrack)
        assertTrue(playing.copy(isPlaying = false).hasTrack)
        assertTrue(playing.copy(hasQueue = false).hasTrack)
        assertFalse(playing.copy(title = "").hasTrack)
        assertFalse(playing.copy(title = " ").hasTrack)
    }

    @Test fun thePlayingItemIsKnownByAnyOfItsProviderIds() = runTest {
        val mapping = """{"item_id":"sp-2","provider_domain":"spotify","provider_instance":"spotify--1"}"""
        queuesJson = Fixtures.QUEUES.replace("\"media_type\":\"track\",\"provider_mappings\":[]", "\"media_type\":\"track\",\"provider_mappings\":[$mapping]")
        val playing = speaker().nowPlaying.value!!.playingItem!!
        val track = MediaItem(itemId = "2", provider = "library", name = "Neon Rain", mediaType = MediaType.TRACK)
        assertTrue(playing.isSameItemAs(track))
        assertTrue(playing.isSameItemAs(track.copy(itemId = "sp-2", provider = "spotify--1")))
        assertFalse(playing.isSameItemAs(track.copy(itemId = "3")))
    }

    @Test fun theArtistAndAlbumPagesComeFromTheQueueItem() = runTest {
        val speaker = speaker()
        val playing = speaker.nowPlaying.value!!
        assertEquals(
            MediaItem(itemId = "5", provider = "library", name = "The Lanterns", uri = "library://artist/5", mediaType = MediaType.ARTIST),
            playing.artistPage,
        )
        assertEquals(
            MediaItem(itemId = "21", provider = "library", name = "Midnight Avenue", uri = "library://album/21", mediaType = MediaType.ALBUM),
            playing.albumPage?.copy(image = null),
        )
        assertEquals(Fixtures.ALBUM_PROXY_ID, playing.albumPage?.image?.proxyId)
        val radio = """{"item_id":"5","provider":"library","name":"Night Radio","uri":"library://radio/5","media_type":"radio","provider_mappings":[],"metadata":{}}"""
        val radioItem = Fixtures.RADIO_ITEM.replace("\"media_item\":null", "\"media_item\":$radio")
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace(Fixtures.CURRENT_ITEM, radioItem))
        assertEquals("Night Radio", speaker.nowPlaying.value?.title)
        assertNull(speaker.nowPlaying.value?.artistPage)
        assertNull(speaker.nowPlaying.value?.albumPage)
    }

    @Test fun anAlbumTheServerCannotListHasNoPage() = runTest {
        queuesJson = Fixtures.QUEUES.replace("\"item_id\":\"21\",\"provider\":\"library\"", "\"item_id\":\"21\",\"provider\":\"external\"")
        val playing = speaker().nowPlaying.value!!
        assertEquals("Midnight Avenue", playing.album)
        assertNull(playing.albumPage)
        assertEquals("The Lanterns", playing.artistPage?.name)
    }

    @Test fun whatPlaysOutsideAQueueHasNoPages() = runTest {
        queuesJson = "[${Fixtures.EMPTY_QUEUE}]"
        val nowPlaying = speaker().nowPlaying.value!!
        assertEquals("The Lanterns", nowPlaying.artist)
        assertEquals("Midnight Avenue", nowPlaying.album)
        assertNull(nowPlaying.artistPage)
        assertNull(nowPlaying.albumPage)
    }

    @Test fun trackRefIsNullWithoutAQueueItem() = runTest {
        queuesJson = "[${Fixtures.EMPTY_QUEUE}]"
        val nowPlaying = speaker().nowPlaying.value!!
        assertEquals("Neon Rain", nowPlaying.title)
        assertNull(nowPlaying.trackRef)
    }

    @Test fun nowPlayingFromCurrentMediaWhenNoQueueItem() = runTest {
        queuesJson = "[${Fixtures.EMPTY_QUEUE}]"
        val nowPlaying = speaker().nowPlaying.value!!
        assertEquals("Neon Rain", nowPlaying.title)
        assertEquals("The Lanterns", nowPlaying.artist)
        assertEquals("The Lanterns · Midnight Avenue", nowPlaying.subtitle)
        assertEquals(
            "https://music.example.com/imageproxy/${Fixtures.PROXY_ID}?size=512&fmt=jpeg",
            nowPlaying.artUrl(ArtSize.S512),
        )
        assertEquals(215, nowPlaying.duration)
        assertFalse(nowPlaying.hasQueue)
        assertFalse(nowPlaying.canSeek)
        assertTrue(nowPlaying.isPlaying)
    }

    @Test fun nothingPlayingGivesEmptyTitle() = runTest {
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        val nowPlaying = speaker.nowPlaying.value!!
        assertEquals("kitchen", nowPlaying.speakerId)
        assertEquals("", nowPlaying.title)
        assertEquals("", nowPlaying.artist)
        assertEquals("", nowPlaying.subtitle)
        assertNull(nowPlaying.artUrl(ArtSize.S512))
        assertNull(nowPlaying.duration)
        assertFalse(nowPlaying.isPlaying)
        assertFalse(nowPlaying.hasQueue)
        assertFalse(nowPlaying.canSeek)
        assertEquals(0.0, speaker.position())

        speaker.next(); speaker.previous(); speaker.skip(10); speaker.seek(30)
        assertEquals(emptyList(), commands())
    }

    @Test fun syncedSpeakerUsesItsLeadersQueue() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        val nowPlaying = speaker.nowPlaying.value!!
        assertEquals("kitchen", nowPlaying.speakerId)
        assertEquals("living", nowPlaying.queueId)
        assertEquals("Neon Rain", nowPlaying.title)
        assertTrue(nowPlaying.hasQueue)
    }

    @Test fun activeSourceNamingAnotherQueueIsFollowed() = runTest {
        val kitchenOnLivingQueue = Fixtures.KITCHEN.replace("\"active_source\":null", "\"active_source\":\"living\"")
        playersJson = players(Fixtures.LIVING_ROOM, kitchenOnLivingQueue)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        val nowPlaying = speaker.nowPlaying.value!!
        assertEquals("living", nowPlaying.queueId)
        assertEquals("Neon Rain", nowPlaying.title)
        assertTrue(nowPlaying.hasQueue)
    }

    @Test fun transportGoesToTheActiveQueue() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        speaker.playPause()
        speaker.next()
        speaker.previous()
        speaker.skip(-10)
        speaker.seek(90)
        assertEquals(
            listOf("play_pause", "next", "previous", "seek", "seek").map { "player_queues/$it" },
            commands(),
        )
        assertTrue(sent.all { it.second!!.string("queue_id") == "living" })
        assertEquals(listOf(40, 90), seekPositions())
    }

    @Test fun skipForwardNearTheEndClampsInsideTheTrack() = runTest {
        queuesJson = Fixtures.QUEUES.replace("\"elapsed_time\":40.0", "\"elapsed_time\":200.0")
        val speaker = speaker()
        speaker.skip(10)
        assertEquals(listOf(214), seekPositions())
        assertTrue(sentArgs("player_queues/skip").isEmpty())
    }

    @Test fun skipBackNearTheStartClampsToZero() = runTest {
        queuesJson = Fixtures.QUEUES.replace("\"elapsed_time\":40.0", "\"elapsed_time\":0.0")
        val speaker = speaker()
        speaker.skip(-30)
        assertEquals(listOf(0), seekPositions())
    }

    @Test fun twoQuickSkipsAddUp() = runTest {
        val speaker = speaker()
        speaker.skip(10)
        speaker.skip(10)
        speaker.skip(-5)
        assertEquals(listOf(60, 70, 65), seekPositions())
    }

    @Test fun skipAfterAFailedSeekUsesTheLivePosition() = runTest {
        var failing = true
        server.on("player_queues/seek") { args ->
            sent += "player_queues/seek" to args
            if (failing) Reply.Fail(999, "busy").also { failing = false } else Reply.Ok(null)
        }
        val speaker = speaker()
        assertFailsWith<MaException> { speaker.skip(10) }
        speaker.skip(10)
        assertEquals(listOf(60, 60), seekPositions())
    }

    @Test fun skipLongAfterTheLastOneUsesTheLivePosition() = runTest {
        val speaker = speaker()
        speaker.skip(10)
        advanceTimeBy(3_000)
        speaker.skip(10)
        assertEquals(listOf(60, 63), seekPositions())
    }

    @Test fun skipTargetResetsWhenTheServerReportsANewPosition() = runTest {
        val speaker = speaker()
        speaker.skip(10)
        event("queue_time_updated", "living", "100.0")
        speaker.skip(10)
        assertEquals(listOf(60, 110), seekPositions())
    }

    @Test fun skipTargetResetsOnTrackChange() = runTest {
        val speaker = speaker()
        speaker.skip(10)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"queue_item_id\":\"qi-2\"", "\"queue_item_id\":\"qi-9\""))
        speaker.skip(10)
        assertEquals(listOf(60, 60), seekPositions())
    }

    @Test fun skipWithUnknownDurationStaysRelative() = runTest {
        playersJson = Fixtures.PLAYERS.replace("\"duration\":215", "\"duration\":null")
        queuesJson = Fixtures.QUEUES.replace("\"duration\":215", "\"duration\":null")
        val speaker = speaker()
        speaker.skip(30)
        assertEquals(30, sentArgs("player_queues/skip").single()["seconds"]!!.jsonPrimitive.int)
        assertTrue(seekPositions().isEmpty())
    }

    /* It is at `elapsed` when the test begins. */
    private fun bookQueue(type: String = "audiobook", chapters: String = CHAPTERS, index: Int = 0, elapsed: Int = 300) =
        """{"queue_id":"living","active":true,"items":2,"current_index":$index,"state":"playing","shuffle_enabled":false,"repeat_mode":"off",
            "elapsed_time":$elapsed,"elapsed_time_last_updated":$SERVER_TIME,"playback_speed":1.5,
            "current_item":{"queue_id":"living","queue_item_id":"b-1","name":"The Kettle","duration":3600,
            "media_item":{"item_id":"4","provider":"library","uri":"library://$type/4","name":"The Kettle","media_type":"$type","authors":["Ada Quill"],
            "podcast":{"item_id":"9","provider":"library","name":"Kettle Hour","media_type":"podcast"},"metadata":{"chapters":$chapters}}}}"""

    private suspend fun TestScope.listeningTo(queue: String): SelectedSpeaker {
        queuesJson = "[$queue]"
        return speaker()
    }

    @Test fun aBookSkipsThirtySecondsAndKeepsItsOrder() = runTest {
        val book = listeningTo(bookQueue()).nowPlaying.value!!
        assertEquals(true to 30, book.isSpoken to book.skipSeconds)
        assertEquals(false, book.canReorder)
        assertEquals("One · Ada Quill", book.subtitle)
        assertEquals("library" to "4", book.chapterPage?.let { it.provider to it.itemId })
        queuesJson = Fixtures.QUEUES
        val track = speaker().nowPlaying.value!!
        assertEquals(false to 10, track.isSpoken to track.skipSeconds)
        assertNull(track.chapterPage)
    }

    @Test fun anEpisodeLeadsToItsPodcast() = runTest {
        val episode = listeningTo(bookQueue(type = "podcast_episode", chapters = "null")).nowPlaying.value!!
        assertEquals("Kettle Hour" to "9", episode.subtitle to episode.artistPage?.itemId)
        assertEquals(true, episode.isSpoken)
        assertNull(episode.chapterPage)
    }

    @Test fun theChapterFollowsThePositionAtTheSpeedOfTheBook() = runTest {
        val speaker = listeningTo(bookQueue())
        assertEquals("One", speaker.nowPlaying.value?.chapter?.name)
        advanceTimeBy(195_000)
        assertEquals("One", speaker.nowPlaying.value?.chapter?.name)
        advanceTimeBy(8_000)
        assertEquals("Two", speaker.nowPlaying.value?.chapter?.name)
        event("queue_time_updated", "living", "1300.0")
        assertEquals("Three", speaker.nowPlaying.value?.chapter?.name)
    }

    @Test fun nextAndPreviousStepThroughTheChapters() = runTest {
        val speaker = listeningTo(bookQueue(elapsed = 700))
        speaker.next()
        speaker.previous()
        speaker.previous()
        speaker.previous()
        assertEquals(listOf(1_200, 600, 0, 0), seekPositions())
        assertEquals(List(4) { "player_queues/seek" }, commands())
    }

    @Test fun pastTheLastChapterNextIsTheNextItem() = runTest {
        val speaker = listeningTo(bookQueue(elapsed = 1_500))
        speaker.next()
        assertEquals(listOf("player_queues/next"), commands())
    }

    @Test fun beforeTheFirstChapterPreviousIsTheItemBefore() = runTest {
        val speaker = listeningTo(bookQueue(index = 1, elapsed = 1))
        speaker.previous()
        assertEquals(listOf("player_queues/previous"), commands())
    }

    @Test fun anEpisodeWithoutChaptersStartsAgainFromItsStart() = runTest {
        val speaker = listeningTo(bookQueue(type = "podcast_episode", chapters = "null", index = 1))
        speaker.previous()
        speaker.next()
        assertEquals(listOf("player_queues/seek", "player_queues/next"), commands())
        assertEquals(listOf(0), seekPositions())
    }

    @Test fun playPauseOnNonQueueSourceUsesPlayerCommand() = runTest {
        playersJson =
            players(Fixtures.LIVING_ROOM.replace("\"active_source\":\"living\"", "\"active_source\":\"line_in\""))
        val speaker = speaker()
        val nowPlaying = speaker.nowPlaying.value!!
        assertFalse(nowPlaying.hasQueue)
        assertEquals("Neon Rain", nowPlaying.title)
        speaker.playPause()
        speaker.next()
        speaker.seek(20)
        assertEquals(listOf("players/cmd/play_pause"), commands())
        assertEquals("living", sent.single().second!!.string("player_id"))
    }

    @Test fun queueActionsGoToTheActiveQueue() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        speaker.play("qi-4")
        speaker.playNext("qi-5")
        speaker.move("qi-3", -1)
        speaker.remove("qi-6")
        speaker.clearQueue()
        assertEquals(
            listOf("play_index", "move_item", "move_item", "delete_item", "clear").map { "player_queues/$it" },
            commands(),
        )
        assertTrue(sent.all { it.second!!.string("queue_id") == "living" })
        assertEquals("qi-4", sentArgs("player_queues/play_index").single().string("index"))
        val moves = sentArgs("player_queues/move_item")
        assertEquals(
            listOf("qi-5" to 0, "qi-3" to -1),
            moves.map { it.string("queue_item_id") to it["pos_shift"]!!.jsonPrimitive.int },
        )
        assertEquals("qi-6", sentArgs("player_queues/delete_item").single().string("item_id_or_index"))
    }

    @Test fun actionsWithNoSelectionDoNothing() = runTest {
        playersJson = players(Fixtures.OFFICE_HIDDEN)
        val speaker = speaker()
        assertNull(speaker.selected.value)
        assertNull(speaker.nowPlaying.value)
        assertEquals(0.0, speaker.position())
        speaker.watchQueue(true); runCurrent()
        assertEquals(QueueList(null, emptyList(), 0, null), speaker.queueList.value)
        speaker.loadMoreQueue(); speaker.retryQueue(); runCurrent()

        speaker.playPause(); speaker.next(); speaker.previous(); speaker.skip(10); speaker.seek(10)
        speaker.toggleShuffle(); speaker.cycleRepeat(); speaker.toggleAutoplay()
        speaker.play("qi-1"); speaker.playNext("qi-1"); speaker.move("qi-1", 1); speaker.remove("qi-1")
        speaker.clearQueue()
        speaker.changeVolume("office", 5); speaker.toggleMuted("office")
        speaker.moveQueueTo("office")
        assertNull(speaker.group.value)
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun cycleRepeatOrder() = runTest {
        val speaker = speaker()
        speaker.cycleRepeat()
        event("queue_updated", "living", playingQueueRepeating("one"))
        speaker.cycleRepeat()
        event("queue_updated", "living", playingQueueRepeating("off"))
        speaker.cycleRepeat()
        assertEquals(listOf("one", "off", "all"), sentArgs("player_queues/repeat").map { it.string("repeat_mode") })

        speaker.toggleShuffle()
        assertEquals("true", sentArgs("player_queues/shuffle").single().string("shuffle_enabled"))
    }

    @Test fun theGroupsVolumeIsItsLoudestAsShownAndTheServerStepsIt() = runTest {
        playersJson = players(LIVING_LEADING_KITCHEN.replace("\"volume_level\":35", "\"volume_level\":60").replace("\"group_volume\":0", "\"group_volume\":60"), KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        assertEquals(60, speaker.group.value?.volume)

        speaker.changeVolume("living", -40); runCurrent()
        val kitchen = speaker.speakers.value.first { it.playerId == "kitchen" }.volumeLevel!!
        assertEquals(maxOf(20, kitchen), speaker.group.value?.volume, "the speaker has not reported yet")
        speaker.stepGroupVolume(up = true)
        speaker.stepGroupVolume(up = false)
        assertEquals("living", sentArgs("players/cmd/group_volume_up").single().string("player_id"))
        assertEquals("living", sentArgs("players/cmd/group_volume_down").single().string("player_id"))
    }

    @Test fun aSpeakerThatPlaysAloneHasNoGroupVolume() = runTest {
        val speaker = speaker()
        assertNull(speaker.group.value?.volume)
        speaker.stepGroupVolume(up = true)
        assertEquals(emptyList(), sentArgs("players/cmd/group_volume_up"))
    }

    @Test fun quickTogglesBuildOnTheValueInFlight() = runTest {
        listOf("player_queues/shuffle", "player_queues/repeat", "player_queues/autoplay", "players/cmd/volume_mute").forEach { command ->
            server.on(command) { args ->
                sent += command to args
                Reply.Silent
            }
        }
        val speaker = speaker()
        repeat(2) { backgroundScope.launch { speaker.toggleShuffle() } }
        repeat(2) { backgroundScope.launch { speaker.toggleAutoplay() } }
        repeat(3) { backgroundScope.launch { speaker.cycleRepeat() } }
        repeat(2) { backgroundScope.launch { speaker.toggleMuted("kitchen") } }
        runCurrent()
        assertEquals(listOf("true", "false"), sentArgs("player_queues/shuffle").map { it.string("shuffle_enabled") })
        assertEquals(listOf("false", "true"), sentArgs("player_queues/autoplay").map { it.string("autoplay_enabled") })
        assertEquals(listOf("one", "off", "all"), sentArgs("player_queues/repeat").map { it.string("repeat_mode") })
        assertEquals(listOf("false", "true"), sentArgs("players/cmd/volume_mute").map { it.string("muted") })
    }

    @Test fun autoplayIsTheGroupLeadersAndFollowsItsQueue() = runTest {
        playersJson = players(LIVING_LEADING_KITCHEN, KITCHEN_SYNCED)
        queuesJson = "[${playingQueueRepeating("off")},${Fixtures.EMPTY_QUEUE}]"
        itemsJson = { _, _ ->
            maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS).jsonArray.take(5)
                .mapIndexed { i, item -> if (i > 2) JsonObject(item.jsonObject + ("added_by_autoplay" to JsonPrimitive(true))) else item }
                .joinToString(",", "[", "]")
        }
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        speaker.watchQueue(true); runCurrent()
        assertEquals(Autoplay(enabled = true, at = 3), speaker.queueList.value?.autoplay)

        speaker.toggleAutoplay()
        assertEquals("living", sentArgs("player_queues/autoplay").single().string("queue_id"))
        assertEquals("false", sentArgs("player_queues/autoplay").single().string("autoplay_enabled"))
        event("queue_updated", "living", playingQueueRepeating("off").replace("\"autoplay_enabled\":true", "\"autoplay_enabled\":false"))
        assertEquals(Autoplay(enabled = false, at = 3), speaker.queueList.value?.autoplay)
        event("queue_updated", "living", playingQueueRepeating("all"))
        assertNull(speaker.queueList.value?.autoplay)
    }

    @Test fun autoplayStaysInItsPlaceWhileTheTracksItAddedLoad() = runTest {
        val items = maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS).jsonArray
        val queue = { count: Int -> playingQueueRepeating("off").replace("\"items\":6", "\"items\":$count") }
        queuesJson = "[${queue(3)},${Fixtures.EMPTY_QUEUE}]"
        itemsJson = { _, _ -> items.take(3).joinToString(",", "[", "]") }
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        val place = Autoplay(enabled = true, at = 3)
        assertEquals(place, speaker.queueList.value?.autoplay)

        event("queue_updated", "living", queue(5))
        assertEquals(5, speaker.queueList.value?.total)
        assertEquals(place, speaker.queueList.value?.autoplay)
    }

    @Test fun positionAdvancesWithTheClock() = runTest {
        val speaker = speaker()
        assertEquals(50.0, speaker.position(), 1e-6)
        advanceTimeBy(5_000)
        assertEquals(55.0, speaker.position(), 1e-6)
    }

    @Test fun aPositionStaysWithItsTrackWhenAnotherOnePlays() = runTest {
        val speaker = speaker()
        val rain = speaker.playingNow.value
        advanceTimeBy(5_000)
        event("queue_updated", "living", playing(3, 44_100).replace("\"elapsed_time\":40.0", "\"elapsed_time\":0.5").replace("1700000000.5", "1700000015.5"))
        val next = speaker.playingNow.value
        assertEquals(listOf("Neon Rain", "Song 3"), listOf(rain, next).map { it?.track?.title })
        assertEquals(listOf(55.0, 0.5), listOf(rain, next).map { speaker.position(it) })
        advanceTimeBy(2_000)
        assertEquals(2.5, speaker.position(), 1e-6)
    }

    @Test fun positionFreezesWhileNotReady() = runTest {
        val speaker = speaker()
        advanceTimeBy(2_000)
        assertEquals(52.0, speaker.position(), 1e-6)
        server.refuse = true
        server.drop(); runCurrent()
        advanceTimeBy(5_000)
        assertEquals(52.0, speaker.position(), 1e-6)
    }

    @Test fun positionStaysFrozenUntilTheQueuesAreReadOnTheNewConnection() = runTest {
        val stack = stack()
        advanceTimeBy(2_000)
        assertEquals(52.0, stack.speaker.position(), 1e-6)
        server.on("player_queues/all") { Reply.Silent }
        server.drop(); advanceTimeBy(5_000); runCurrent()
        assertIs<SessionState.Ready>(stack.session.state.value)
        assertEquals(52.0, stack.speaker.position(), 1e-6)
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(queuesJson)) }
        advanceTimeBy(35_000); runCurrent()
        assertTrue(stack.speaker.position() > 80)
    }

    @Test fun aFrozenPositionBelongsToItsSpeaker() = runTest {
        val speaker = speaker()
        assertEquals(50.0, speaker.position(), 1e-6)
        server.refuse = true
        server.drop(); runCurrent()
        speaker.select("kitchen"); runCurrent()
        assertEquals(0.0, speaker.position(), 1e-6)
    }

    @Test fun watchQueueLoadsUntilCurrentItemIsCovered() = runTest {
        queuesJson = "[$BIG_QUEUE]"
        itemsJson = ::bigQueueItems
        val speaker = speaker()
        assertNull(speaker.queueList.value)
        speaker.watchQueue(true); runCurrent()
        val list = speaker.queueList.value!!
        assertEquals(listOf(0, 500), itemOffsets())
        assertTrue(sentArgs("player_queues/items").all { it["limit"]!!.jsonPrimitive.int == 500 })
        assertEquals("living", list.queueId)
        assertEquals(1000, list.items.size)
        assertEquals(1200, list.total)
        assertEquals("b-730", list.currentItemId)

        speaker.watchQueue(false); runCurrent()
        assertNull(speaker.queueList.value)
    }

    @Test fun loadMoreAppendsNextPage() = runTest {
        queuesJson = "[$BIG_QUEUE]"
        itemsJson = ::bigQueueItems
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        speaker.loadMoreQueue(); runCurrent()
        val items = speaker.queueList.value!!.items
        assertEquals(1200, items.size)
        assertEquals((0 until 1200).map { "b-$it" }, items.map { it.queueItemId })
        speaker.loadMoreQueue(); runCurrent()
        assertEquals(listOf(0, 500, 1000), itemOffsets())
    }

    @Test fun askingAgainWhileAPageLoadsAddsNoOther() = runTest {
        queuesJson = "[${BIG_QUEUE.replace("\"current_index\":730", "\"current_index\":0")}]"
        itemsJson = ::bigQueueItems
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        repeat(3) { speaker.loadMoreQueue() }
        runCurrent()
        assertEquals(listOf(0, 500), itemOffsets())
        speaker.loadMoreQueue(); runCurrent()
        assertEquals(1200, speaker.queueList.value!!.items.size)
    }

    @Test fun duplicateItemsAcrossPagesAreDropped() = runTest {
        queuesJson = "[$BIG_QUEUE]"
        itemsJson = { offset, limit -> bigQueueItems((offset - 1).coerceAtLeast(0), limit) }
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        assertEquals((0 until 999).map { "b-$it" }, speaker.queueList.value!!.items.map { it.queueItemId })
        speaker.loadMoreQueue(); runCurrent()
        val ids = speaker.queueList.value!!.items.map { it.queueItemId }
        assertEquals(ids.distinct(), ids)
        assertEquals((0 until 1200).map { "b-$it" }, ids)
    }

    @Test fun nonQueueSourceHasNoQueueToWatch() = runTest {
        playersJson =
            players(Fixtures.LIVING_ROOM.replace("\"active_source\":\"living\"", "\"active_source\":\"line_in\""))
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        assertEquals(QueueList(null, emptyList(), 0, null), speaker.queueList.value)
        assertTrue(itemOffsets().isEmpty())
        speaker.clearQueue(); speaker.moveQueueTo("kitchen")
        assertEquals(emptyList(), commands())
    }

    @Test fun failedQueueLoadIsReportedAndRetried() = runTest {
        var failing = true
        server.on("player_queues/items") { args ->
            sent += "player_queues/items" to args
            if (failing) Reply.Fail(999, "busy") else Reply.Ok(maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS))
        }
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        assertEquals(QueueList("living", emptyList(), 6, "qi-2", failed = true), speaker.queueList.value)
        failing = false
        speaker.retryQueue(); runCurrent()
        val list = speaker.queueList.value!!
        assertEquals(6, list.items.size)
        assertFalse(list.failed)
    }

    @Test fun failedPageIsReportedAndRetried() = runTest {
        queuesJson = "[$BIG_QUEUE]"
        var failing = false
        server.on("player_queues/items") { args ->
            sent += "player_queues/items" to args
            val offset = args!!["offset"]!!.jsonPrimitive.int
            if (failing && offset >= 1000) Reply.Fail(999, "busy")
            else Reply.Ok(maJson.parseToJsonElement(bigQueueItems(offset, args["limit"]!!.jsonPrimitive.int)))
        }
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        failing = true
        speaker.loadMoreQueue(); runCurrent()
        assertEquals(1000, speaker.queueList.value!!.items.size)
        assertTrue(speaker.queueList.value!!.failed)
        failing = false
        speaker.retryQueue(); runCurrent()
        assertEquals(1200, speaker.queueList.value!!.items.size)
        assertFalse(speaker.queueList.value!!.failed)
    }

    @Test fun itemsChangedReloadsTheWatchedQueue() = runTest {
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        assertEquals(6, speaker.queueList.value!!.items.size)
        assertEquals("qi-2", speaker.queueList.value!!.currentItemId)

        val fewer = maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS).jsonArray.drop(1).joinToString(",", "[", "]")
        itemsJson = { _, _ -> fewer }
        event("queue_items_updated", "kitchen", Fixtures.EMPTY_QUEUE)
        assertEquals(1, itemOffsets().size)
        event("queue_items_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"items\":6", "\"items\":5"))
        assertEquals(listOf(0, 0), itemOffsets())
        assertEquals(5, speaker.queueList.value!!.items.size)
        assertEquals(5, speaker.queueList.value!!.total)
    }

    @Test fun staleVolumeEventsDoNotStepBack() = runTest {
        fun kitchenAt(level: Int) = Fixtures.KITCHEN.replace("\"volume_level\":20", "\"volume_level\":$level")
        playersJson = players(Fixtures.LIVING_ROOM, kitchenAt(40))
        server.on("players/cmd/volume_set") { args ->
            sent += "players/cmd/volume_set" to args
            Reply.Silent
        }
        val stack = stack()
        val speaker = stack.speaker
        speaker.select("kitchen"); runCurrent()
        fun shown() = stack.players.players.value.first { it.playerId == "kitchen" }.volumeLevel to
            speaker.selected.value?.volumeLevel

        repeat(3) { launch { speaker.changeVolume("kitchen", 5) } }
        runCurrent()
        assertEquals(listOf(45, 50, 55), volumesSent())
        assertEquals(55 to 55, shown())
        event("player_updated", "kitchen", kitchenAt(45))
        assertEquals(55 to 55, shown())
        event("player_updated", "kitchen", kitchenAt(50))
        assertEquals(55 to 55, shown())

        event("player_updated", "kitchen", kitchenAt(55))
        server.received
            .filter { it["command"]?.jsonPrimitive?.content == "players/cmd/volume_set" }
            .map { it.getValue("message_id").jsonPrimitive.content }
            .forEach { server.push("""{"message_id":"$it","result":null}""") }
        runCurrent()
        assertEquals(55 to 55, shown())
        event("player_updated", "kitchen", kitchenAt(30))
        assertEquals(30 to 30, shown())
    }

    @Test fun quickVolumePressesAccumulate() = runTest {
        val kitchenAt40 = Fixtures.KITCHEN.replace("\"volume_level\":20", "\"volume_level\":40")
        playersJson = players(Fixtures.LIVING_ROOM, kitchenAt40, Fixtures.PATIO)
        val speaker = speaker()
        repeat(3) { launch { speaker.changeVolume("kitchen", 5) } }
        runCurrent()
        assertEquals(listOf(45, 50, 55), volumesSent())
        assertTrue(sentArgs("players/cmd/volume_set").all { it.string("player_id") == "kitchen" })

        speaker.changeVolume("kitchen", 60)
        speaker.changeVolume("patio", 5)
        assertEquals(listOf(45, 50, 55, 100), volumesSent())

        speaker.toggleMuted("kitchen")
        assertEquals("false", sentArgs("players/cmd/volume_mute").single().string("muted"))
    }

    @Test fun speakerRowsReflectSelectionGroupingAndStatus() = runTest {
        val denPaused = """{"player_id":"den","name":"Den","playback_state":"paused"}"""
        val bath = """{"player_id":"bath","name":"Bath"}"""
        playersJson = players(LIVING_LEADING_KITCHEN, KITCHEN_SYNCED, denPaused, bath, Fixtures.PATIO)
        val speaker = speaker()
        val rows = speaker.speakerRows.value.associateBy { it.player.playerId }
        assertEquals(listOf("bath", "den", "kitchen", "living", "patio"), speaker.speakerRows.value.map { it.player.playerId })

        fun SpeakerRow.flags() = listOf(selected, canReceiveQueue)
        assertEquals(listOf(false, true), rows.getValue("bath").flags())
        assertEquals(SpeakerStatus.Idle, rows.getValue("bath").status)
        assertEquals(listOf(false, true), rows.getValue("den").flags())
        assertEquals(SpeakerStatus.Paused, rows.getValue("den").status)
        assertEquals(listOf(false, false), rows.getValue("kitchen").flags())
        assertEquals(SpeakerStatus.Grouped("Living Room"), rows.getValue("kitchen").status)
        assertEquals(listOf(true, false), rows.getValue("living").flags())
        assertEquals(SpeakerStatus.Playing("Neon Rain"), rows.getValue("living").status)
        assertEquals(listOf(false, false), rows.getValue("patio").flags())
        assertEquals(SpeakerStatus.Unavailable, rows.getValue("patio").status)

        speaker.select("den"); runCurrent()
        val afterSelect = speaker.speakerRows.value.associateBy { it.player.playerId }
        assertTrue(afterSelect.getValue("den").selected)
        assertFalse(afterSelect.getValue("living").selected)
    }

    private fun SelectedSpeaker.row(id: String) = speakerRows.value.single { it.player.playerId == id }

    @Test fun onlyASpeakerWithATrackOfItsOwnOffersPlayAndPause() = runTest {
        val den = """{"player_id":"den","name":"Den","playback_state":"paused","current_media":{"title":"Slow Tide"}}"""
        val away = Fixtures.PATIO.replace("\"current_media\":null", "\"current_media\":{\"title\":\"Slow Tide\"}")
        playersJson = players(LIVING_LEADING_KITCHEN, KITCHEN_SYNCED, den, """{"player_id":"bath","name":"Bath"}""", away)
        val speaker = speaker()
        assertEquals(mapOf("bath" to false, "den" to true, "kitchen" to false, "living" to true, "patio" to false), speaker.speakerRows.value.associate { it.player.playerId to it.canPlayPause })
        assertEquals(listOf("kitchen", "living"), speaker.speakerRows.value.filter { it.isPlaying }.map { it.player.playerId })
    }

    @Test fun whatPlaysOrIsPausedCanBeStoppedAndAGroupOnlyAsAWhole() = runTest {
        val den = """{"player_id":"den","name":"Den","playback_state":"paused","current_media":{"title":"Slow Tide"}}"""
        val away = Fixtures.PATIO.replace("\"playback_state\":\"idle\"", "\"playback_state\":\"playing\"")
        playersJson = players(LIVING_LEADING_KITCHEN, KITCHEN_SYNCED, den, """{"player_id":"bath","name":"Bath"}""", away)
        val speaker = speaker()
        assertEquals(
            mapOf("bath" to null, "den" to StopReach.SPEAKER, "kitchen" to StopReach.GROUP, "living" to StopReach.GROUP, "patio" to null),
            speaker.speakerRows.value.associate { it.player.playerId to it.stops },
        )
        assertEquals(StopReach.GROUP, speaker.nowPlaying.value?.stops)

        assertEquals(Stopped("Den", StopReach.SPEAKER), speaker.stopSpeaker("den"))
        assertEquals(Stopped("Living Room", StopReach.GROUP), speaker.stopSpeaker("kitchen"))
        assertNull(speaker.stopSpeaker("bath"))
        assertNull(speaker.stopSpeaker("patio"))
        assertEquals(listOf("den", "kitchen"), sentArgs("players/cmd/stop").map { it.string("player_id") })
        assertEquals("living", speaker.selectedId())
    }

    @Test fun nothingIsAwaitedAfterAStop() = runTest {
        val paused = Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")
        queuesJson = "[$paused]"
        silent("player_queues/play_media")
        val speaker = speaker()
        backgroundScope.launch { runCatching { speaker.playPlaylist() } }
        runCurrent()
        assertTrue(speaker.nowPlaying.value!!.isStarting)
        speaker.stopSpeaker("living")
        event("queue_updated", "living", paused.replace("\"state\":\"paused\"", "\"state\":\"idle\""))
        advanceTimeBy(5_000)
        val now = speaker.nowPlaying.value!!
        assertFalse(now.isStarting || now.showsStarting || now.isPlaying)
        assertNull(speaker.askedMusic.value)
        assertNull(now.stops)
        assertEquals(SpeakerStatus.Idle, speaker.row("living").status)
    }

    @Test fun aRowSaysWhatNowPlayingSays() = runTest {
        val speaker = speaker()
        assertTrue(speaker.row("living").isPlaying)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\""))
        assertEquals(false, speaker.nowPlaying.value?.isPlaying)
        assertFalse(speaker.row("living").isPlaying)
        assertEquals(SpeakerStatus.Paused, speaker.row("living").status)
    }

    @Test fun anotherSpeakerPausesAndPlaysWithoutBeingSelected() = runTest {
        playersJson = PLAYERS_WITH_OWN
        queuesJson = players(Fixtures.PLAYING_QUEUE, OWN_QUEUE)
        val speaker = speaker()
        speaker.setOwnPlayerId(OWN_ID); runCurrent()
        speaker.select(OWN_ID); runCurrent()

        speaker.playPauseSpeaker("living")
        assertEquals(listOf("players/cmd/pause"), commands())
        assertEquals("living", sentArgs("players/cmd/pause").single().string("player_id"))
        assertEquals(OWN_ID, speaker.selectedId())

        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\""))
        speaker.playPauseSpeaker("living")
        assertEquals("living", sentArgs("players/cmd/play").single().string("player_id"))
        assertEquals(0, speaker.playsAskedHere.value)

        speaker.playPauseSpeaker(OWN_ID)
        assertEquals(OWN_ID, sentArgs("players/cmd/pause").last().string("player_id"))
        assertEquals(3, commands().size)
    }

    @Test fun theSelectedSpeakerIsPlayedAndPausedAsFromItsRow() = runTest {
        val speaker = speaker()
        assertEquals("living", speaker.selectedId())
        speaker.pauseSelected()
        speaker.playPauseSpeaker("living")
        val paused = Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")
        event("queue_updated", "living", paused)
        speaker.playSelected()
        listOf(Fixtures.PLAYING_QUEUE, paused).forEach { event("queue_updated", "living", it) }
        speaker.playPauseSpeaker("living")
        assertEquals(listOf("pause", "pause", "play", "play").map { "players/cmd/$it" }, commands())
        assertTrue(sent.filter { it.first.startsWith("players/cmd/") }.all { it.second!!.string("player_id") == "living" })
    }

    @Test fun playOnThisDevicesRowIsAskedHere() = runTest {
        playersJson = PLAYERS_WITH_OWN
        queuesJson = players(Fixtures.PLAYING_QUEUE, OWN_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\""))
        val speaker = speaker()
        speaker.setOwnPlayerId(OWN_ID); runCurrent()
        speaker.playPauseSpeaker(OWN_ID)
        assertEquals(listOf("players/cmd/play"), commands())
        assertEquals(1, speaker.playsAskedHere.value)
    }

    @Test fun anUnavailableOrUnknownSpeakerIsSentNothing() = runTest {
        val speaker = speaker()
        speaker.playPauseSpeaker("patio")
        speaker.playPauseSpeaker("attic")
        assertEquals(emptyList(), commands())
    }

    @Test fun aRenameShowsEverywhere() = runTest {
        playersJson = players(LIVING_LEADING_KITCHEN, KITCHEN_SYNCED, Fixtures.PATIO)
        val speaker = speaker()
        event("player_updated", "living", LIVING_LEADING_KITCHEN.replace("Living Room", "Lounge"))
        assertEquals("Lounge", speaker.selected.value?.name)
        assertEquals("Lounge", speaker.nowPlaying.value?.speakerName)
        assertEquals("Lounge", speaker.row("living").player.name)
        assertEquals("Lounge", speaker.group.value?.leader?.name)
        assertEquals(SpeakerStatus.Grouped("Lounge"), speaker.row("kitchen").status)
    }

    @Test fun moveQueueToTransfersThenSelects() = runTest {
        val speaker = speaker()
        speaker.moveQueueTo("kitchen"); runCurrent()
        val transfer = sentArgs("player_queues/transfer").single()
        assertEquals("living" to "kitchen", transfer.string("source_queue_id") to transfer.string("target_queue_id"))
        assertEquals("kitchen", speaker.selectedId())
        assertEquals("kitchen", chosen(settings))
    }

    @Test fun aMoveChosenBeforeTheQueuesArriveWaitsForThem() = runTest {
        queuesJson = "[]"
        val speaker = speaker()
        val move = launch { speaker.moveQueueTo("kitchen") }
        runCurrent()
        assertTrue(sentArgs("player_queues/transfer").isEmpty())
        event("queue_added", "living", Fixtures.PLAYING_QUEUE)
        move.join()
        val transfer = sentArgs("player_queues/transfer").single()
        assertEquals("living" to "kitchen", transfer.string("source_queue_id") to transfer.string("target_queue_id"))
        assertEquals("kitchen", speaker.selectedId())
    }

    @Test fun theLatestMoveChosenWhileWaitingIsTheOnlyOneMade() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, Fixtures.KITCHEN, DEN)
        queuesJson = "[]"
        val speaker = speaker()
        val first = launch { speaker.moveQueueTo("kitchen") }
        runCurrent()
        val second = launch { speaker.moveQueueTo("den") }
        runCurrent()
        event("queue_added", "living", Fixtures.PLAYING_QUEUE)
        first.join(); second.join()
        val transfer = sentArgs("player_queues/transfer").single()
        assertEquals("living" to "den", transfer.string("source_queue_id") to transfer.string("target_queue_id"))
        assertEquals("den", speaker.selectedId())
    }

    @Test fun aMoveWhoseQueueNeverArrivesFailsAfterFiveSeconds() = runTest {
        queuesJson = "[]"
        val speaker = speaker()
        val failure = backgroundScope.async { runCatching { speaker.moveQueueTo("kitchen") }.exceptionOrNull() }
        advanceTimeBy(4_900); runCurrent()
        assertFalse(failure.isCompleted)
        advanceTimeBy(200); runCurrent()
        assertTrue(failure.await() is MaException)
        assertTrue(sentArgs("player_queues/transfer").isEmpty())
        assertEquals("living", speaker.selectedId())
    }

    @Test fun playMediaTargetsTheLeadersQueueWithOption() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        assertTrue(speaker.playMedia(listOf("library://album/21"), PlayOption.NEXT))
        val expected = buildJsonObject {
            put("queue_id", "living")
            put("media", "library://album/21")
            put("option", "next")
        }
        assertEquals(listOf("player_queues/play_media" to expected), sent.toList())
    }

    @Test fun aMemberOfAGroupPlayerPlaysToTheGroupPlayerNotToItsSyncLeader() = runTest {
        val group = """{"player_id":"ground","name":"Ground floor","type":"group","playback_state":"playing","active_source":"ground","group_members":["living","kitchen"]}"""
        playersJson = players(
            Fixtures.LIVING_ROOM.replace("\"active_group\":null", "\"active_group\":\"ground\""),
            KITCHEN_SYNCED.replace("\"active_group\":null", "\"active_group\":\"ground\""),
            group,
        )
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"queue_id\":\"living\"", "\"queue_id\":\"ground\"")}]"
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        assertEquals("ground", speaker.nowPlaying.value?.queueId)
        speaker.playMedia(listOf("library://album/21"), PlayOption.REPLACE)
        assertEquals("ground", sentArgs("player_queues/play_media").single().string("queue_id"))
    }

    @Test fun playMediaSendsAListForSeveralUris() = runTest {
        val speaker = speaker()
        assertTrue(speaker.playMedia(listOf("library://track/1", "library://track/2"), PlayOption.ADD))
        val args = sentArgs("player_queues/play_media").single()
        assertEquals(listOf("library://track/1", "library://track/2"), args.getValue("media").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("add", args.string("option"))
        assertEquals("living", args.string("queue_id"))
    }

    @Test fun playMediaWithStartItem() = runTest {
        val speaker = speaker()
        assertTrue(speaker.playMedia(listOf("library://playlist/8"), PlayOption.REPLACE, startItem = "library://track/104"))
        val expected = buildJsonObject {
            put("queue_id", "living")
            put("media", "library://playlist/8")
            put("option", "replace")
            put("start_item", "library://track/104")
        }
        assertEquals(expected, sentArgs("player_queues/play_media").single())
    }

    private suspend fun TestScope.sentFromTheThirdOfFour(): JsonObject {
        assertTrue(speaker().playFrom(List(4) { "library://track/${it + 1}" }, "library://track/3"))
        return sentArgs("player_queues/play_media").single()
    }

    private fun playedFrom(vararg tracks: Int) = buildJsonObject {
        put("queue_id", "living")
        put("media", JsonArray(tracks.map { JsonPrimitive("library://track/$it") }))
        put("option", "replace")
        put("start_item", "library://track/3")
    }

    @Test fun playFromSendsTheListFromTheChosenTrackOn() = runTest {
        assertEquals(playedFrom(3, 4), sentFromTheThirdOfFour())
    }

    @Test fun playFromKeepsTheTracksBeforeForAQueueThatShuffles() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true")}]"
        assertEquals(playedFrom(3, 4, 1, 2), sentFromTheThirdOfFour())
    }

    @Test fun playFromTakesNoShuffleOverFromAnEndlessMix() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"shuffle_enabled\":false", "\"shuffle_enabled\":true").replace("\"is_dynamic\":false", "\"is_dynamic\":true")}]"
        assertEquals(playedFrom(3, 4), sentFromTheThirdOfFour())
    }

    @Test fun aTrackOnAPagePlaysThatPageFromItOn() = runTest {
        val speaker = speaker()
        val pages = listOf(MediaType.ALBUM, MediaType.PLAYLIST, MediaType.PODCAST)
        pages.forEach { page ->
            assertTrue(speaker.playOnPage(page, "library://$page/1", "library://track/3", on = "kitchen") { error("the server knows this list") })
        }
        val expected = pages.map {
            buildJsonObject {
                put("queue_id", "kitchen")
                put("media", "library://$it/1")
                put("option", "replace")
                put("start_item", "library://track/3")
            }
        }
        assertEquals(expected, sentArgs("player_queues/play_media"))
    }

    @Test fun aTrackOnAnArtistsPagePlaysTheTracksListedThere() = runTest {
        speaker().playOnPage(MediaType.ARTIST, "library://artist/1", "library://track/3") { List(4) { "library://track/${it + 1}" } }
        assertEquals(playedFrom(3, 4), sentArgs("player_queues/play_media").single())
    }

    private val ownFollowing = OWN_TV.replace("\"synced_to\":null", "\"synced_to\":\"living\"")
    private val ownLeading = OWN_TV.replace("\"group_members\":[]", "\"group_members\":[\"$OWN_ID\",\"kitchen\"]")
    private val ownPaused = OWN_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")

    private suspend fun TestScope.leavesBy(own: String, target: String, removed: String, queue: String = OWN_QUEUE) {
        playersJson = players(Fixtures.LIVING_ROOM, Fixtures.KITCHEN, own)
        queuesJson = "[${Fixtures.PLAYING_QUEUE},$queue]"
        val speaker = stack(ownSettings()).speaker
        val left = async { speaker.leaveOthers() }
        runCurrent()
        assertFalse(left.isCompleted)
        val args = sentArgs("players/cmd/set_members").single()
        assertEquals(target, args.string("target_player"))
        assertEquals(listOf(removed), args.getValue("player_ids_to_remove").jsonArray.map { it.jsonPrimitive.content })
        event("player_updated", OWN_ID, OWN_TV)
        assertTrue(left.await())
    }

    @Test fun aFollowerLeavesItsGroupAndTheOthersPlayOn() = runTest { leavesBy(ownFollowing, target = "living", removed = OWN_ID) }

    @Test fun aLeaderTakesItselfOutSoThatTheOthersPlayOn() = runTest { leavesBy(ownLeading, target = OWN_ID, removed = OWN_ID) }

    private fun olderServer() {
        server.helloJson = FakeMaServer.HELLO_2_10_16.replace("2.10.16", "2.10.15")
    }

    @Test fun aLeaderHandsAPausedQueueOverOrLetsTheOthersGoWhereItCannot() = runTest {
        leavesBy(ownLeading, target = OWN_ID, removed = OWN_ID, queue = ownPaused)
        sent.clear()
        olderServer()
        leavesBy(ownLeading, target = OWN_ID, removed = "kitchen", queue = ownPaused)
    }

    private val ownStarting = OWN_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"").replace("\"extra_attributes\":{}", "\"extra_attributes\":{\"play_action_in_progress\":true}")

    @Test fun aGroupThatIsStartingIsNotEnded() = runTest {
        assertStays(ownStarting)
        olderServer()
        assertStays(ownStarting)
    }

    @Test fun aGroupWhoseLeaderIsNotShownIsLeftToo() = runTest {
        leavesBy(OWN_TV.replace("\"active_group\":null", "\"active_group\":\"hidden\""), target = "hidden", removed = OWN_ID)
    }

    private suspend fun TestScope.assertStays(queue: String = OWN_QUEUE) {
        playersJson = players(Fixtures.LIVING_ROOM, Fixtures.KITCHEN, ownLeading)
        queuesJson = "[$queue]"
        assertFalse(stack(ownSettings()).speaker.leaveOthers())
        assertEquals(emptyList(), commands())
    }

    @Test fun aLeaderStaysWhereTheServerWouldSilenceTheOthers() = runTest {
        olderServer()
        assertStays()
    }

    @Test fun aRefusalToLetGoIsSaid() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, ownFollowing)
        server.on("players/cmd/set_members") { Reply.Fail(9, "not allowed") }
        assertFalse(stack(ownSettings()).speaker.leaveOthers())
    }

    @Test fun aGroupThatDoesNotLetGoIsSaid() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, ownFollowing)
        assertFalse(stack(ownSettings()).speaker.leaveOthers())
    }

    @Test fun aDeviceThatIsAloneSendsNothingToLeave() = runTest {
        playersJson = PLAYERS_WITH_OWN
        assertTrue(stack(ownSettings()).speaker.leaveOthers())
        assertEquals(emptyList(), commands())
    }

    @Test fun playOnThisDeviceDoesNotStartAfreshWhatPlays() = runTest {
        playersJson = PLAYERS_WITH_OWN
        queuesJson = "[$OWN_QUEUE]"
        stack(ownSettings()).speaker.playOwn()
        assertEquals(emptyList(), commands())
        queuesJson = "[$ownPaused]"
        stack(ownSettings()).speaker.playOwn()
        assertEquals(listOf("player_queues/resume"), commands())
    }

    @Test fun shuffledPlaySaysSoInTheSameCommand() = runTest {
        speaker().playMedia(listOf("library://album/21"), PlayOption.REPLACE, shuffled = true)
        val expected = buildJsonObject {
            put("queue_id", "living")
            put("media", "library://album/21")
            put("option", "replace")
            put("shuffle", true)
        }
        assertEquals(listOf("player_queues/play_media" to expected), sent.toList())
    }

    private fun silent(command: String) = server.on(command) { args ->
        sent += command to args
        Reply.Silent
    }

    private val justNamed = Fixtures.PLAYING_QUEUE
        .replace(Regex("\"queue_item_id\":\"[^\"]*\""), "\"queue_item_id\":\"next-one\"")
        .replace(Regex("\"elapsed_time\":[0-9.]+"), "\"elapsed_time\":0")
        .replace(Regex("\"elapsed_time_last_updated\":[0-9.]+"), "\"elapsed_time_last_updated\":$SERVER_TIME")

    private val playlist = AskedMusic.Media(listOf("library://playlist/8"), PlayOption.REPLACE)

    private suspend fun SelectedSpeaker.playPlaylist() = playMedia(playlist.uris, playlist.option)

    @Test fun aSecondPressWhileTheMusicIsOnItsWayIsNotSent() = runTest {
        silent("player_queues/play_media")
        val speaker = speaker()
        val presses = List(3) { async { runCatching { speaker.playPlaylist() } } }
        runCurrent()
        assertEquals(playlist, speaker.askedMusic.value)
        assertEquals(1, sentArgs("player_queues/play_media").size)
        advanceTimeBy(76_000)
        presses.forEach { assertIs<NoReplyException>(it.await().exceptionOrNull()) }
        runCurrent()
        assertNull(speaker.askedMusic.value)
    }

    @Test fun otherMusicAskedForMeanwhileIsSentAndIsWhatIsAwaited() = runTest {
        silent("player_queues/play_media")
        val speaker = speaker()
        val other = playlist.copy(uris = listOf("library://playlist/9"))
        backgroundScope.launch { runCatching { speaker.playPlaylist() } }
        runCurrent()
        backgroundScope.launch { runCatching { speaker.playMedia(other.uris, other.option) } }
        runCurrent()
        assertEquals(2, sentArgs("player_queues/play_media").size)
        assertEquals(other, speaker.askedMusic.value)
    }

    /* The server answers at once where the speaker was already playing, before the new music starts. */
    @Test fun aSecondPressRightAfterTheAnswerIsNotSentWhileTheMusicStarts() = runTest {
        val speaker = speaker()
        speaker.playPlaylist()
        event("queue_updated", "living", justNamed)
        advanceTimeBy(1_300)
        assertTrue(speaker.playPlaylist())
        assertEquals(1, sentArgs("player_queues/play_media").size)
        speaker.playMedia(listOf("library://playlist/9"), PlayOption.REPLACE)
        assertEquals(2, sentArgs("player_queues/play_media").size)
    }

    private fun TestScope.heardOfStops(speaker: SelectedSpeaker) = mutableListOf<String>().also { said ->
        backgroundScope.launch { speaker.stoppedEarly.collect { said += it } }
        runCurrent()
    }

    private val stoppedByItself = justNamed.replace("\"state\":\"playing\"", "\"state\":\"idle\"")

    @Test fun aSpeakerThatStopsByItselfSoonAfterTheStartIsTold() = runTest {
        val speaker = speaker()
        val said = heardOfStops(speaker)
        speaker.playPlaylist()
        event("queue_updated", "living", justNamed)
        advanceTimeBy(15_000)
        event("queue_updated", "living", stoppedByItself)
        assertFalse(speaker.nowPlaying.value!!.run { isPlaying || isStarting })
        advanceTimeBy(2_001)
        assertEquals(listOf(speaker.nowPlaying.value!!.speakerName), said)
    }

    @Test fun aPauseFromHereOrAnotherStartIsNoSuchStop() = runTest {
        val speaker = speaker()
        val said = heardOfStops(speaker)
        val ends = listOf<suspend () -> Unit>(
            { speaker.pauseSelected() },
            { speaker.stopSpeaker("living") },
            { event("queue_updated", "living", stoppedByItself); event("queue_updated", "living", justNamed) },
        )
        ends.forEach { end ->
            speaker.playPlaylist()
            event("queue_updated", "living", justNamed)
            advanceTimeBy(6_000)
            end()
            if (end !== ends.last()) event("queue_updated", "living", stoppedByItself)
            advanceTimeBy(3_000)
        }
        assertEquals(emptyList(), said)
    }

    @Test fun aPressLaterInAStartThatTakesLongIsAnotherTry() = runTest {
        val speaker = speaker()
        speaker.playPlaylist()
        event("queue_updated", "living", justNamed)
        advanceTimeBy(6_000)
        speaker.playPlaylist()
        assertEquals(2, sentArgs("player_queues/play_media").size)
    }

    @Test fun addingTheSameTwiceAddsItTwice() = runTest {
        silent("player_queues/play_media")
        val speaker = speaker()
        repeat(2) { backgroundScope.launch { runCatching { speaker.playMedia(listOf("library://track/1"), PlayOption.ADD) } } }
        runCurrent()
        assertEquals(2, sentArgs("player_queues/play_media").size)
        assertNull(speaker.askedMusic.value)
    }

    @Test fun theTrackThatIsStillHeardKeepsPlayingWhileOtherMusicIsLookedUp() = runTest {
        silent("player_queues/play_media")
        val speaker = speaker()
        val before = speaker.nowPlaying.value
        backgroundScope.launch { runCatching { speaker.playPlaylist() } }
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"extra_attributes\":{},\"radio", "\"extra_attributes\":{\"play_action_in_progress\":true},\"radio"))
        assertEquals(before, speaker.nowPlaying.value)
        assertTrue(speaker.nowPlaying.value!!.isHeard)
        speaker.playPause()
        assertEquals("player_queues/play_pause", commands().last())
    }

    @Test fun aStoppedSpeakerIsStartingFromThePressUntilTheServerRefuses() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        silent("player_queues/play_media")
        val speaker = speaker()
        val press = async { runCatching { speaker.playPlaylist() } }
        runCurrent()
        val now = speaker.nowPlaying.value!!
        assertTrue(now.showsStarting && !now.isPlaying)
        assertEquals(SpeakerStatus.Starting, speaker.speakerRows.value.first { it.player.playerId == "living" }.status)
        speaker.playPause()
        speaker.playPauseSpeaker("living")
        speaker.playSelected()
        assertEquals(listOf("player_queues/play_media"), commands())
        advanceTimeBy(76_000)
        assertIs<NoReplyException>(press.await().exceptionOrNull())
        runCurrent()
        assertFalse(speaker.nowPlaying.value!!.isStarting)
    }

    @Test fun aTrackThatIsNeverHeardIsNotAwaitedForEver() = runTest {
        val speaker = speaker()
        event("queue_updated", "living", justNamed)
        assertTrue(speaker.nowPlaying.value!!.isStarting)
        advanceTimeBy(2_100)
        assertTrue(speaker.nowPlaying.value!!.showsStarting)
        speaker.playPause()
        assertEquals(emptyList(), commands())
        advanceTimeBy(15_000)
        assertFalse(speaker.nowPlaying.value!!.isHeard)
        assertEquals(0.0, speaker.position())
        advanceTimeBy(5_000)
        assertTrue(speaker.nowPlaying.value!!.isHeard)
        speaker.playPause()
        assertEquals(listOf("player_queues/play_pause"), commands())
    }

    @Test fun everyPressOnPlayShowsTheWaitOnEveryControlAtOnce() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        listOf("player_queues/play_media", "player_queues/play_pause", "player_queues/resume", "players/cmd/play").forEach(::silent)
        val presses = listOf<suspend SelectedSpeaker.() -> Unit>(
            { playPause() },
            { playSelected() },
            { playPauseSpeaker("living") },
            { playMedia(playlist.uris, playlist.option) },
        )
        presses.forEach { press ->
            val speaker = stack(MapSettings()).speaker
            val job = backgroundScope.launch { runCatching { speaker.press() } }
            runCurrent()
            val now = speaker.nowPlaying.value
            assertTrue(now!!.showsStarting)
            assertTrue(assertIs<Glance.Track>(glanceOf(now)).showsStarting)
            assertTrue(assertIs<HeroPage.Track>(homeHeroOf(now, null)?.pages?.first()).showsStarting)
            assertTrue(speaker.speakerRows.value.first { it.player.playerId == "living" }.showsStarting)
            job.cancel()
            runCurrent()
            assertFalse(speaker.nowPlaying.value!!.showsStarting)
        }
    }

    /* The reply is heard of on its own way, and the server may still tell of the stopped queue after it. */
    @Test fun aPlayThatWasTakenShowsTheWaitUntilTheSpeakerPlays() = runTest {
        listOf("idle", "paused").forEach { state ->
            val stopped = Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"$state\"")
            queuesJson = "[$stopped]"
            val presses = listOf<suspend SelectedSpeaker.() -> Unit>(
                { playPause() },
                { playSelected() },
                { playPauseSpeaker("living") },
                { playMedia(playlist.uris, playlist.option) },
            )
            presses.forEach { press ->
                val speaker = stack(MapSettings()).speaker
                speaker.press()
                advanceTimeBy(400)
                assertTrue(speaker.nowPlaying.value!!.showsStarting, state)
                event("queue_updated", "living", stopped)
                assertTrue(speaker.nowPlaying.value!!.showsStarting, state)
                event("queue_updated", "living", Fixtures.PLAYING_QUEUE)
                assertTrue(speaker.nowPlaying.value!!.isHeard, state)
                event("queue_updated", "living", stopped)
                assertFalse(speaker.nowPlaying.value!!.isStarting, state)
            }
        }
    }

    @Test fun aPlayThatWasTakenAndIsNeverHeardIsNotAwaitedForEver() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        val speaker = speaker()
        speaker.playPause()
        runCurrent()
        assertTrue(speaker.nowPlaying.value!!.showsStarting)
        advanceTimeBy(3_100)
        val now = speaker.nowPlaying.value!!
        assertFalse(now.isStarting || now.showsStarting || now.isPlaying)
        speaker.playPause()
        assertEquals(List(2) { "player_queues/play_pause" }, commands())
    }

    @Test fun aPauseHeardBeforeTheReplyToPlayEndsTheWaitWithIt() = runTest {
        val stopped = Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"paused\"")
        queuesJson = "[$stopped]"
        silent("player_queues/play_pause")
        val speaker = speaker()
        backgroundScope.launch { speaker.playPause() }
        runCurrent()
        assertTrue(speaker.nowPlaying.value!!.isStarting)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE)
        event("queue_updated", "living", stopped)
        server.push("""{"message_id":${server.received.last { it.string("command") == "player_queues/play_pause" }.getValue("message_id")},"result":null}""")
        runCurrent()
        assertFalse(speaker.nowPlaying.value!!.isStarting)
    }

    @Test fun aSkipOnAStoppedSpeakerKeepsTheGrace() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        silent("player_queues/next")
        val speaker = speaker()
        backgroundScope.launch { runCatching { speaker.next() } }
        runCurrent()
        assertFalse(speaker.nowPlaying.value!!.showsStarting)
        advanceTimeBy(2_100)
        assertTrue(speaker.nowPlaying.value!!.showsStarting)
    }

    @Test fun aPlayThatIsRefusedGoesBackToStopped() = runTest {
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        server.on("player_queues/play_media") { Reply.Fail(2, "No playable items found") }
        val speaker = speaker()
        assertFailsWith<MaException> { speaker.playPlaylist() }
        runCurrent()
        val now = speaker.nowPlaying.value!!
        assertFalse(now.isStarting || now.showsStarting || now.isPlaying)
    }

    @Test fun aPauseRightAfterASkipIsStillSent() = runTest {
        val speaker = speaker()
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"elapsed_time\":40.0,\"elapsed_time_last_updated\":1700000000.5", "\"elapsed_time\":0,\"elapsed_time_last_updated\":$SERVER_TIME"))
        val now = speaker.nowPlaying.value!!
        assertTrue(now.isStarting && now.showsPlaying)
        speaker.playPause()
        assertEquals(listOf("player_queues/play_pause"), commands())
    }

    @Test fun playMediaWithNoSpeakerReturnsFalseAndSendsNothing() = runTest {
        playersJson = players(Fixtures.OFFICE_HIDDEN)
        val speaker = speaker()
        assertFalse(speaker.playMedia(listOf("library://track/1"), PlayOption.PLAY))
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun playMediaOnUnavailableSpeakerReturnsFalse() = runTest {
        val speaker = speaker()
        event("player_updated", "living", Fixtures.LIVING_ROOM.replace("\"available\":true", "\"available\":false"))
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.playMedia(listOf("library://track/1"), PlayOption.PLAY))
        assertEquals(emptyList(), sent.toList())
    }

    private fun sleeping(expiresAt: Double?, mode: String? = null) =
        Fixtures.LIVING_ROOM.replace("\"output_protocols\":[]", "\"output_protocols\":[],\"sleep_timer_expires_at\":$expiresAt,\"sleep_timer_mode\":${mode?.let { "\"$it\"" }}")

    @Test fun theSleepTimerCountsDownInMinutesUntilItIsGone() = runTest {
        val speaker = speaker()
        assertEquals(SleepTimer.Off, speaker.sleepTimer.value)
        event("player_updated", "living", sleeping(SERVER_TIME + 900))
        assertEquals(SleepTimer.Minutes(15), speaker.sleepTimer.value)
        advanceTimeBy(62_000); runCurrent()
        assertEquals(SleepTimer.Minutes(14), speaker.sleepTimer.value)
        advanceTimeBy(830_000); runCurrent()
        assertEquals(SleepTimer.Minutes(1), speaker.sleepTimer.value)
        event("player_updated", "living", sleeping(null))
        assertEquals(SleepTimer.Off, speaker.sleepTimer.value)
    }

    @Test fun theSleepTimerIsTheGroupLeaders() = runTest {
        playersJson = players(sleeping(SERVER_TIME + 1_800), KITCHEN_SYNCED)
        val speaker = speaker()
        speaker.select("kitchen"); runCurrent()
        assertEquals(SleepTimer.Minutes(30), speaker.sleepTimer.value)
        speaker.setSleepTimer(SleepTimer.Minutes(50))
        assertEquals("living", sentArgs("players/sleep_timer/set").single().string("player_id"))
        assertEquals("3000", sentArgs("players/sleep_timer/set").single().string("seconds"))
    }

    @Test fun onlyAServerThatKnowsItStopsAtTheEndOfTheTrack() = runTest {
        assertFalse(speaker().canStopAtEnd.value)
    }

    @Test fun theEndOfTheTrackIsNotOfferedWhileNothingPlays() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        assertFalse(speaker().canStopAtEnd.value)
    }

    @Test fun aServerFrom211StopsAtTheEndOfTheTrack() = runTest {
        server.helloJson = FakeMaServer.HELLO_2_11_1
        val speaker = speaker()
        assertTrue(speaker.canStopAtEnd.value)
        speaker.setSleepTimer(SleepTimer.EndOfTrack)
        val expected = buildJsonObject {
            put("player_id", "living")
            put("mode", "end_of_item")
        }
        assertEquals(listOf("players/sleep_timer/set" to expected), sent.toList())
        event("player_updated", "living", sleeping(null, "end_of_item"))
        assertEquals(SleepTimer.EndOfTrack, speaker.sleepTimer.value)
        speaker.setSleepTimer(SleepTimer.Off)
        assertEquals("players/sleep_timer/clear", commands().last())
    }

    @Test fun anEndlessMixIsAPlaylistMadeFromTheItemsUri() {
        assertEquals("radio_playlist://playlist/library://artist/5", endlessMixOf("library://artist/5"))
        assertEquals(setOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK), MediaType.entries.filter(::hasEndlessMix).toSet())
    }

    @Test fun aQueueThatOrdersItselfSaysSo() = runTest {
        val speaker = speaker()
        assertFalse(speaker.nowPlaying.value!!.ordersItself)
        event("queue_updated", "living", Fixtures.PLAYING_QUEUE.replace("\"is_dynamic\":false", "\"is_dynamic\":true"))
        assertTrue(speaker.nowPlaying.value!!.ordersItself)
    }

    @Test fun defaultPlayOptionByType() {
        assertEquals(PlayOption.PLAY, defaultPlayOption(MediaType.TRACK))
        listOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST, MediaType.RADIO).forEach {
            assertEquals(PlayOption.REPLACE, defaultPlayOption(it), it.name)
        }
    }

    @Test fun reconnectRestoresEverything() = runTest {
        val speaker = speaker()
        speaker.watchQueue(true); runCurrent()
        assertEquals(6, speaker.queueList.value!!.items.size)

        val lounge = Fixtures.LIVING_ROOM.replace("\"name\":\"Living Room\"", "\"name\":\"Lounge\"")
        playersJson = players(lounge, Fixtures.KITCHEN)
        val liveQueue = Fixtures.PLAYING_QUEUE
            .replace("\"name\":\"Neon Rain\"", "\"name\":\"Neon Rain (Live)\"")
            .replace("\"items\":6", "\"items\":5")
        queuesJson = "[$liveQueue]"
        val fewer = maJson.parseToJsonElement(Fixtures.QUEUE_ITEMS).jsonArray.drop(1).joinToString(",", "[", "]")
        itemsJson = { _, _ -> fewer }
        server.drop(); advanceTimeBy(1_001); runCurrent()

        assertEquals(listOf("Kitchen", "Lounge"), speaker.speakers.value.map { it.name })
        assertEquals("living", speaker.selectedId())
        assertEquals("Neon Rain (Live)", speaker.nowPlaying.value?.title)
        assertEquals("Lounge", speaker.nowPlaying.value?.speakerName)
        val list = speaker.queueList.value!!
        assertEquals(5, list.items.size)
        assertEquals(5, list.total)
    }

    private fun ownSettings(vararg extra: Pair<String, String>) = MapSettings("own_player_id" to OWN_ID, *extra)

    @Test fun ownPlayerIsListedThoughPrivateAndHidden() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val speaker = stack(ownSettings()).speaker
        assertEquals(listOf(OWN_ID, "kitchen", "living", "patio"), speaker.speakers.value.map { it.playerId })
        val rows = speaker.speakerRows.value
        assertEquals(listOf(OWN_ID), rows.filter { it.isOwn }.map { it.player.playerId })
        assertEquals(listOf(OWN_ID, "kitchen", "living", "patio"), rows.map { it.player.playerId })
    }

    @Test fun ownPlayerDisabledOnTheServerIsKnownAsDisabled() = runTest {
        var enabled = false
        server.on("config/players/get") { args ->
            assertEquals(OWN_ID, args!!["player_id"]!!.jsonPrimitive.content)
            Reply.Ok(buildJsonObject { put("enabled", enabled) })
        }
        val speaker = stack(ownSettings()).speaker
        assertTrue(speaker.ownDisabled.value)

        enabled = true
        event("player_added", OWN_ID, OWN_TV)
        assertFalse(speaker.ownDisabled.value)

        enabled = false
        event("player_removed", OWN_ID, "null")
        assertTrue(speaker.ownDisabled.value)
    }

    @Test fun ownPlayerIsNotDisabledWhenTheServerWillNotSay() = runTest {
        assertFalse(stack(ownSettings()).speaker.ownDisabled.value)
        playersJson = PLAYERS_WITH_OWN
        server.on("config/players/get") { Reply.Ok(buildJsonObject { put("enabled", false) }) }
        assertFalse(stack(ownSettings()).speaker.ownDisabled.value)
    }

    @Test fun ownPlayerNotReturnedByServerIsNotListed() = runTest {
        val speaker = stack(ownSettings()).speaker
        advanceTimeBy(8_001); runCurrent()
        assertEquals(listOf("kitchen", "living", "patio"), speaker.speakers.value.map { it.playerId })
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.isOwnSelected.value)
        assertNull(speaker.ownNowPlaying.value)
        assertTrue(speaker.speakerRows.value.none { it.isOwn })
    }

    @Test fun defaultsToOwnPlayerWhenNothingWasChosen() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val speaker = speaker()
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.isOwnSelected.value)

        speaker.setOwnPlayerId(OWN_ID); runCurrent()
        assertEquals(OWN_ID, speaker.selectedId())
        assertTrue(speaker.isOwnSelected.value)
        assertNull(chosen(settings))
    }

    @Test fun explicitChoiceBeatsOwnPlayer() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val stored = stack(ownSettings("selected_player" to "kitchen")).speaker
        assertEquals("kitchen", stored.selectedId())
        assertFalse(stored.isOwnSelected.value)

        val speaker = stack(ownSettings()).speaker
        assertEquals(OWN_ID, speaker.selectedId())
        speaker.select("living"); runCurrent()
        assertEquals("living", speaker.selectedId())
        speaker.select(OWN_ID); runCurrent()
        assertEquals(OWN_ID, speaker.selectedId())
        assertTrue(speaker.isOwnSelected.value)
    }

    @Test fun selectionLeavesAndReturnsToTheOwnPlayer() = runTest {
        val speaker = stack(ownSettings()).speaker
        advanceTimeBy(8_001); runCurrent()
        assertEquals("living", speaker.selectedId())

        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())

        event("player_removed", OWN_ID, "null")
        speaker.setOwnSpeakerGaveUp(true); runCurrent()
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.isOwnSelected.value)
        speaker.setOwnSpeakerGaveUp(false)
        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())

        event("player_removed", OWN_ID, "null")
        speaker.select("kitchen"); runCurrent()
        event("player_added", OWN_ID, OWN_TV)
        assertEquals("kitchen", speaker.selectedId())
    }

    @Test fun anOwnPlayerRemovedWhileDisconnectedKeepsTheSelection() = runTest {
        listOf(ownSettings(), ownSettings("selected_player" to OWN_ID)).forEach { settings ->
            playersJson = PLAYERS_WITH_OWN
            val speaker = stack(settings).speaker
            advanceTimeBy(8_001); runCurrent()
            val seen = mutableListOf<String?>()
            backgroundScope.launch { speaker.selected.collect { seen += it?.playerId } }
            runCurrent()

            playersJson = Fixtures.PLAYERS
            event("player_removed", OWN_ID, "null")
            advanceTimeBy(600_000); runCurrent()
            assertTrue(speaker.waitingForOwn.value)
            speaker.playPause(); speaker.next(); speaker.toggleShuffle(); speaker.clearQueue()
            assertFalse(speaker.playMedia(listOf("library://track/1"), PlayOption.PLAY))
            assertEquals(emptyList(), commands())

            event("player_added", OWN_ID, OWN_TV)
            assertFalse(speaker.waitingForOwn.value)
            assertEquals(listOf(OWN_ID, null, OWN_ID), seen)
        }
    }

    @Test fun aReconnectWithoutTheOwnPlayerKeepsTheSelection() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val speaker = stack(ownSettings()).speaker
        assertEquals(OWN_ID, speaker.selectedId())
        playersJson = Fixtures.PLAYERS
        server.drop(); advanceTimeBy(20_000); runCurrent()
        assertEquals(listOf("kitchen", "living", "patio"), speaker.speakers.value.map { it.playerId })
        assertNull(speaker.selected.value)
        assertTrue(speaker.waitingForOwn.value)
    }

    @Test fun aReconnectKeepsTheShownSpeakerWhileTheOwnPlayerIsAway() = runTest {
        val speaker = stack(ownSettings()).speaker
        advanceTimeBy(8_001); runCurrent()
        val seen = mutableListOf<String?>()
        backgroundScope.launch { speaker.selected.collect { seen += it?.playerId } }
        server.drop(); advanceTimeBy(20_000); runCurrent()
        assertEquals(listOf<String?>("living"), seen)
    }

    @Test fun anotherSpeakerCanBeChosenWhileWaitingForTheOwnPlayer() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val speaker = stack(ownSettings()).speaker
        event("player_removed", OWN_ID, "null")
        speaker.select("kitchen"); runCurrent()
        assertEquals("kitchen", speaker.selectedId())
        assertFalse(speaker.waitingForOwn.value)
    }

    @Test fun anOwnPlayerDisabledOnTheServerIsNotWaitedFor() = runTest {
        playersJson = PLAYERS_WITH_OWN
        server.on("config/players/get") { Reply.Ok(buildJsonObject { put("enabled", false) }) }
        val speaker = stack(ownSettings()).speaker
        event("player_removed", OWN_ID, "null")
        assertFalse(speaker.waitingForOwn.value)
        assertEquals("living", speaker.selectedId())
    }

    @Test fun aChosenOwnPlayerIsWaitedForOnAColdStart() = runTest {
        val speaker = stack(ownSettings("selected_player" to OWN_ID)).speaker
        assertNull(speaker.selected.value)
        assertTrue(speaker.waitingForOwn.value)
        advanceTimeBy(8_001); runCurrent()
        assertFalse(speaker.waitingForOwn.value)
        assertNull(speaker.selected.value)
        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())
    }

    @Test fun aChosenOwnPlayerThatGivesUpIsNotReplacedByAnotherRoom() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val speaker = stack(ownSettings("selected_player" to OWN_ID)).speaker
        event("player_removed", OWN_ID, "null")
        speaker.setOwnSpeakerGaveUp(true); runCurrent()
        assertFalse(speaker.waitingForOwn.value)
        assertNull(speaker.selected.value)
        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())
    }

    @Test fun aNewOwnIdKeepsTheChoiceOfThisDeviceAndIsWaitedForOnlyEightSeconds() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val settings = ownSettings("selected_player" to OWN_ID)
        val speaker = stack(settings).speaker
        advanceTimeBy(8_001); runCurrent()
        speaker.setOwnPlayerId("new-own"); runCurrent()
        assertEquals("new-own", chosen(settings))
        assertNull(speaker.selected.value)
        assertFalse(speaker.waitingForOwn.value)
    }

    @Test fun anotherAccountIsNotKeptWaitingForAnOwnPlayerOnlyTheLastOneHad() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val stack = stack(ownSettings())
        assertEquals(OWN_ID, stack.speaker.selectedId())
        playersJson = Fixtures.PLAYERS
        stack.session.leave()
        stack.session.signIn("https://music.example.com", "guest", "pw"); runCurrent()
        assertTrue(stack.speaker.waitingForOwn.value)
        advanceTimeBy(8_001); runCurrent()
        assertFalse(stack.speaker.waitingForOwn.value)
        assertEquals("living", stack.speaker.selectedId())
    }

    @Test fun pausingThisDeviceSaysWhetherItIsListed() = runTest {
        assertFalse(stack(ownSettings()).speaker.pauseOwn())
        playersJson = PLAYERS_WITH_OWN
        assertTrue(stack(ownSettings()).speaker.pauseOwn())
    }

    @Test fun coldStartWaitsForTheOwnPlayerBeforeFallingBack() = runTest {
        val speaker = stack(ownSettings()).speaker
        assertNull(speaker.selected.value)
        assertTrue(speaker.waitingForOwn.value)
        advanceTimeBy(7_000); runCurrent()
        assertNull(speaker.selected.value)

        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())
        assertFalse(speaker.waitingForOwn.value)
    }

    @Test fun fallsBackAfterEightSecondsWithoutTheOwnPlayer() = runTest {
        val speaker = stack(ownSettings()).speaker
        advanceTimeBy(7_999); runCurrent()
        assertNull(speaker.selected.value)
        advanceTimeBy(2); runCurrent()
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.waitingForOwn.value)

        event("player_added", OWN_ID, OWN_TV)
        assertEquals(OWN_ID, speaker.selectedId())
    }

    @Test fun fallsBackAtOnceWhenTheLocalSpeakerIsUnavailable() = runTest {
        val speaker = stack(ownSettings()).speaker
        assertNull(speaker.selected.value)
        speaker.setOwnSpeakerGaveUp(true); runCurrent()
        assertEquals("living", speaker.selectedId())
        assertFalse(speaker.waitingForOwn.value)
    }

    @Test fun anExplicitChoiceIsNotDelayed() = runTest {
        val speaker = stack(ownSettings("selected_player" to "kitchen")).speaker
        assertEquals("kitchen", speaker.selectedId())
        assertFalse(speaker.waitingForOwn.value)

        val noOwnId = speaker()
        assertEquals("living", noOwnId.selectedId())
    }

    @Test fun ownPlayerIdSurvivesANewInstance() = runTest {
        val stack = stack()
        assertNull(stack.speaker.ownPlayerId.value)
        stack.speaker.setOwnPlayerId(OWN_ID); runCurrent()
        assertEquals(OWN_ID, stack.speaker.ownPlayerId.value)
        assertEquals(OWN_ID, settings.getStringOrNull("own_player_id"))

        val again = SelectedSpeaker(stack.players, stack.queues, stack.clock, stack.session, settings, Preferences(settings), backgroundScope)
        assertEquals(OWN_ID, again.ownPlayerId.value)

        again.setOwnPlayerId(null); runCurrent()
        assertNull(again.ownPlayerId.value)
        assertNull(settings.getStringOrNull("own_player_id"))
    }

    @Test fun switchingThisDeviceOffStopsItSelectsAnotherSpeakerAndKeepsItsId() = runTest {
        playersJson = players(Fixtures.KITCHEN, OWN_TV)
        queuesJson = "[$OWN_QUEUE]"
        val settings = ownSettings("selected_player" to OWN_ID)
        val speaker = stack(settings).speaker
        assertEquals(OWN_ID, speaker.selectedId())

        speaker.setUseAsSpeaker(false); runCurrent()
        assertEquals(listOf("player_queues/pause"), commands())
        assertEquals("kitchen", speaker.selectedId())
        assertEquals(listOf("kitchen"), speaker.speakers.value.map { it.playerId })
        assertTrue(speaker.speakerRows.value.none { it.isOwn })
        assertNull(speaker.ownPlayerId.value)
        assertFalse(speaker.pauseOwn())
        speaker.select(OWN_ID); runCurrent()
        assertEquals("kitchen", speaker.selectedId())
        assertEquals(OWN_ID, settings.getStringOrNull("own_player_id"))

        val restarted = stack(settings).speaker
        assertEquals("kitchen", restarted.selectedId())
        assertFalse(restarted.waitingForOwn.value)

        restarted.setUseAsSpeaker(true); runCurrent()
        assertEquals(OWN_ID, restarted.ownPlayerId.value)
        assertEquals(OWN_ID, restarted.selectedId())
    }

    @Test fun switchingThisDeviceOffKeepsAnotherChosenSpeakerAndSendsNothingWhileIdle() = runTest {
        playersJson = PLAYERS_WITH_OWN
        val settings = ownSettings("selected_player" to "kitchen")
        val speaker = stack(settings).speaker
        speaker.setUseAsSpeaker(false); runCurrent()
        assertEquals(emptyList(), commands())
        assertEquals("kitchen", speaker.selectedId())
        assertEquals("kitchen", stack(settings).speaker.selectedId())
    }

    @Test fun aDeviceThatPlaysAlongLeavesItsGroupWhenSwitchedOff() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, OWN_TV.replace("\"synced_to\":null", "\"synced_to\":\"living\""))
        val speaker = stack(ownSettings()).speaker
        speaker.setUseAsSpeaker(false); runCurrent()
        assertEquals(listOf("players/cmd/set_members"), commands())
        val args = sentArgs("players/cmd/set_members").single()
        assertEquals("living", args.string("target_player"))
        assertEquals(listOf(OWN_ID), args.getValue("player_ids_to_remove").jsonArray.map { it.jsonPrimitive.content })
    }

    private fun assertOnlyLeft(leaderId: String) {
        assertEquals(listOf("players/cmd/set_members"), commands())
        val args = sentArgs("players/cmd/set_members").single()
        assertEquals(leaderId, args.string("target_player"))
        assertEquals(listOf(OWN_ID), args.getValue("player_ids_to_remove").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(emptyList(), args.getValue("player_ids_to_add").jsonArray.toList())
    }

    @Test fun aMemberThatStopsLeavesItsGroupAndPausesNoRoom() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, OWN_TV.replace("\"synced_to\":null", "\"synced_to\":\"living\""))
        assertFalse(stack(ownSettings()).speaker.stopOwn())
        assertOnlyLeft("living")
    }

    @Test fun aMemberLeavesEvenBeforeItsGroupIsSeenPlaying() = runTest {
        playersJson = players(
            Fixtures.LIVING_ROOM.replace("\"playback_state\":\"playing\"", "\"playback_state\":\"idle\""),
            OWN_TV.replace("\"synced_to\":null", "\"synced_to\":\"living\""),
        )
        queuesJson = "[${Fixtures.PLAYING_QUEUE.replace("\"state\":\"playing\"", "\"state\":\"idle\"")}]"
        assertFalse(stack(ownSettings()).speaker.stopOwn())
        assertOnlyLeft("living")
    }

    @Test fun aLeaderThatStopsPausesItsGroup() = runTest {
        playersJson = players(
            OWN_TV.replace("\"group_members\":[]", "\"group_members\":[\"$OWN_ID\",\"kitchen\"]"),
            Fixtures.KITCHEN.replace("\"synced_to\":null", "\"synced_to\":\"$OWN_ID\""),
        )
        queuesJson = "[$OWN_QUEUE]"
        val stack = stack(ownSettings())
        assertTrue(playsWithOthers(OWN_ID, stack.players.players.value))
        assertTrue(stack.speaker.stopOwn())
        assertEquals(listOf("player_queues/pause"), commands())
        assertEquals(OWN_ID, sentArgs("player_queues/pause").single().string("queue_id"))
    }

    @Test fun aSpeakerAloneThatStopsPausesAndAnUnlistedOneSendsNothing() = runTest {
        assertFalse(stack(ownSettings()).speaker.stopOwn())
        assertEquals(emptyList(), commands())
        playersJson = players(Fixtures.KITCHEN, OWN_TV)
        queuesJson = "[$OWN_QUEUE]"
        assertTrue(stack(ownSettings()).speaker.stopOwn())
        assertEquals(listOf("player_queues/pause"), commands())
    }

    @Test fun aRefusedStopIsNotTakenForOne() = runTest {
        playersJson = players(Fixtures.LIVING_ROOM, OWN_TV.replace("\"synced_to\":null", "\"synced_to\":\"living\""))
        server.on("players/cmd/set_members") { Reply.Fail(1, "a static member") }
        assertFailsWith<MaException> { stack(ownSettings()).speaker.stopOwn() }
    }

    @Test fun thisDeviceGoesOffEvenWhenTheServerRefusesToStopIt() = runTest {
        playersJson = players(Fixtures.KITCHEN, OWN_TV)
        queuesJson = "[$OWN_QUEUE]"
        server.on("player_queues/pause") { Reply.Fail(1, "no") }
        val speaker = stack(ownSettings()).speaker
        speaker.setUseAsSpeaker(false); runCurrent()
        assertEquals("kitchen", speaker.selectedId())
    }

    @Test fun ownCommandsTargetTheOwnQueueWhileAnotherSpeakerIsSelected() = runTest {
        playersJson = PLAYERS_WITH_OWN
        queuesJson = "[${Fixtures.PLAYING_QUEUE},${Fixtures.EMPTY_QUEUE},$OWN_QUEUE]"
        val speaker = stack(ownSettings("selected_player" to "living")).speaker
        assertEquals("living", speaker.selectedId())

        speaker.pauseOwn()
        speaker.resumeOwn()
        speaker.playPauseOwn()
        speaker.nextOwn()
        speaker.previousOwn()
        speaker.skipOwn(-10)
        speaker.seekOwn(90)
        assertEquals(
            listOf("pause", "resume", "play_pause", "next", "previous", "seek", "seek").map { "player_queues/$it" },
            commands(),
        )
        assertTrue(sent.all { it.second!!.string("queue_id") == OWN_ID })
        assertEquals(listOf(40, 90), seekPositions())
        assertEquals(50.0, speaker.ownPosition(), 1e-6)
        advanceTimeBy(5_000)
        assertEquals(55.0, speaker.ownPosition(), 1e-6)
    }

    @Test fun pauseAndResumeOnANonQueueSourceUsePlayerCommands() = runTest {
        playersJson = players(
            Fixtures.LIVING_ROOM,
            OWN_TV.replace("\"active_source\":\"$OWN_ID\"", "\"active_source\":\"line_in\""),
        )
        queuesJson = "[${Fixtures.PLAYING_QUEUE},$OWN_QUEUE]"
        val speaker = stack(ownSettings("selected_player" to "living")).speaker
        speaker.pauseOwn()
        speaker.resumeOwn()
        assertEquals(listOf("players/cmd/pause", "players/cmd/play"), commands())
        assertTrue(sent.all { it.second!!.string("player_id") == OWN_ID })
    }

    @Test fun ownCommandsAreNoOpsWithoutAnOwnPlayer() = runTest {
        val noId = speaker()
        val notReturned = stack(ownSettings()).speaker
        listOf(noId, notReturned).forEach { speaker ->
            speaker.pauseOwn(); speaker.resumeOwn(); speaker.playPauseOwn()
            speaker.nextOwn(); speaker.previousOwn(); speaker.skipOwn(10); speaker.seekOwn(10)
            assertEquals(0.0, speaker.ownPosition())
            assertNull(speaker.ownNowPlaying.value)
        }
        assertEquals(emptyList(), sent.toList())
    }

    @Test fun ownNowPlayingFollowsTheOwnPlayer() = runTest {
        playersJson = PLAYERS_WITH_OWN
        queuesJson = "[${Fixtures.PLAYING_QUEUE},$OWN_QUEUE]"
        val speaker = stack(ownSettings("selected_player" to "living")).speaker
        assertEquals("Neon Rain", speaker.nowPlaying.value?.title)
        val own = speaker.ownNowPlaying.value!!
        assertEquals(OWN_ID, own.speakerId)
        assertEquals("Lounge TV", own.speakerName)
        assertEquals("Tidal Lights", own.title)
        assertEquals(OWN_ID, own.queueId)

        event("player_removed", OWN_ID, "null")
        assertNull(speaker.ownNowPlaying.value)
        assertEquals("Neon Rain", speaker.nowPlaying.value?.title)
    }

    private companion object {
        val COMMANDS = listOf(
            "pause", "resume", "play_pause", "next", "previous", "skip", "seek", "play_index", "shuffle", "repeat",
            "move_item", "delete_item", "clear", "transfer", "play_media", "autoplay",
        ).map { "player_queues/$it" } +
            listOf("play_pause", "pause", "play", "stop", "volume_set", "volume_mute", "group_volume_up", "group_volume_down", "set_members").map { "players/cmd/$it" } +
            listOf("players/sleep_timer/set", "players/sleep_timer/clear")
    }
}
