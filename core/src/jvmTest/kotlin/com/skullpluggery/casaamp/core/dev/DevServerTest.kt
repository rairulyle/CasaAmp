package com.skullpluggery.casaamp.core.dev

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathFixes
import com.skullpluggery.casaamp.core.audio.PathOutcome
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.PlayingAudio
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.audio.pathFixesOf
import com.skullpluggery.casaamp.core.audio.albumQualityOf
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.audio.qualityLineOf
import com.skullpluggery.casaamp.core.library.AlbumRows
import com.skullpluggery.casaamp.core.library.ArtistReleases
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.library.FolderBrowser
import com.skullpluggery.casaamp.core.library.ItemQualities
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.TrackRows
import com.skullpluggery.casaamp.core.library.trackVersionLine
import com.skullpluggery.casaamp.core.library.LikeOutcome
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.listened
import com.skullpluggery.casaamp.core.library.PlayedMark
import com.skullpluggery.casaamp.core.library.ListenedLog
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.library.LibraryMembers
import com.skullpluggery.casaamp.core.library.KnownMembers
import com.skullpluggery.casaamp.core.library.itemOrNull
import com.skullpluggery.casaamp.core.library.POPULAR_TRACK_LIMIT
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.albumPage
import com.skullpluggery.casaamp.core.library.artistDayOf
import com.skullpluggery.casaamp.core.library.artistPage
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.outdates
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.releaseSections
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsRepository
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.playback.Autoplay
import com.skullpluggery.casaamp.core.playback.GroupChoice
import com.skullpluggery.casaamp.core.playback.Membership
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.core.party.PartyMark
import com.skullpluggery.casaamp.core.party.PartyRepository
import com.skullpluggery.casaamp.core.party.partyMarkOf
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.PlayingFrom
import com.skullpluggery.casaamp.core.playback.StopReach
import com.skullpluggery.casaamp.core.playback.Stopped
import com.skullpluggery.casaamp.core.playback.endlessMixOf
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.players.ChannelSetting
import com.skullpluggery.casaamp.core.players.CrossfadeLength
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.core.players.SoundSettings
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.players.SpeakerSettings
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.BrowserReturn
import com.skullpluggery.casaamp.core.session.ChangeAddressResult
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.SignInStop
import com.skullpluggery.casaamp.core.statistics.LibraryTotals
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import com.skullpluggery.casaamp.core.statistics.StatisticsUnsupportedException
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.takeFrom
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import com.skullpluggery.casaamp.core.tags.PlayTag
import com.skullpluggery.casaamp.core.tags.TagTaps
import com.skullpluggery.casaamp.core.tags.TapResult
import com.skullpluggery.casaamp.core.tags.decodePlayTag
import com.skullpluggery.casaamp.core.tags.encodePlayTag
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class DevServerTest {
    /* Added to the real clock, so a test need not wait for a track or a timer to end. */
    @Volatile private var skipped = 0
    private val now = { System.currentTimeMillis() / 1000.0 + skipped }
    private val server = DevServer(0, now = now).apply { start() }
    private val newer = lazy { DevServer(0, serverVersion = "2.11.1", now = now).apply { start() } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val client = MaClient(KtorSocketFactory(http), scope)
    private val session = MaSession(client, SettingsSessionStore(MapSettings()), "casaamp-dev-test", scope)
    private val clock = ServerClock(client, session, scope, now)
    private val players = PlayersRepository(client, session, scope)
    private val queues = QueuesRepository(client, session, clock, scope)
    private val speaker = SelectedSpeaker(players, queues, clock, session, MapSettings(), Preferences(MapSettings()), scope)
    private val library = LibraryRepository(client)
    private val baseUrl = server.address

    private val DevServer.address get() = "http://127.0.0.1:$boundPort"

    @After
    fun tearDown() {
        scope.cancel()
        http.close()
        browser.close()
        server.stop()
        if (newer.isInitialized()) newer.value.stop()
    }

    @Test
    fun signsInAndListsSpeakers() = devTest {
        signIn()
        val speakers = speaker.speakers.awaitFirst { it.isNotEmpty() }
        assertEquals(listOf("Bedroom", "Kitchen", "Living Room", "Office", "Study Web Player"), speakers.map { it.name })
        assertFalse(speakers.single { it.name == "Office" }.available)
        assertEquals(8, players.players.value.size)
    }

    @Test
    fun wrongPasswordIsRejected() = devTest {
        session.start()
        assertEquals(SignInResult.Failed(SignInError.WRONG_CREDENTIALS), session.signIn(baseUrl, "demo", "nope"))
    }

    @Test
    fun playPauseRoundTrip() = devTest {
        signIn()
        val playing = speaker.nowPlaying.awaitFirst { it?.isPlaying == true }!!
        assertEquals(DevWorld.LIVING_ROOM, playing.speakerId)
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == false }
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
    }

    @Test
    fun aSpeakerAndItsQueuePauseAndGoOn() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.KITCHEN))
        suspend fun awaitState(state: PlaybackState) = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.state == state }
        awaitState(PlaybackState.PLAYING)
        repeat(2) { queues.pause(DevWorld.LIVING_ROOM) }
        val paused = awaitState(PlaybackState.PAUSED).getValue(DevWorld.LIVING_ROOM)
        queues.resume(DevWorld.LIVING_ROOM)
        val resumed = awaitState(PlaybackState.PLAYING).getValue(DevWorld.LIVING_ROOM)
        assertEquals(paused.currentItem?.queueItemId, resumed.currentItem?.queueItemId)
        assertEquals(paused.elapsedTime, resumed.elapsedTime)
        players.pause(DevWorld.KITCHEN)
        awaitState(PlaybackState.PAUSED)
        players.play(DevWorld.KITCHEN)
        awaitState(PlaybackState.PLAYING)
        players.setMembers(DevWorld.LIVING_ROOM, remove = listOf(DevWorld.KITCHEN))
        assertEquals(8, errorCodeOf { players.play(DevWorld.KITCHEN) })
        assertEquals(8, errorCodeOf { queues.resume(DevWorld.KITCHEN) })
        players.play(DevWorld.OFFICE)
        players.pause(DevWorld.OFFICE)
    }

    @Test
    fun aSpeakerIsPausedAndPlayedFromItsRow() = devTest { pausesAndPlaysFromItsRow() }

    @Test
    fun from211ASpeakerIsPausedAndPlayedFromItsRow() = devTest { pausesAndPlaysFromItsRow(newer.value) }

    private suspend fun pausesAndPlaysFromItsRow(on: DevServer = server) {
        signIn(on)
        speaker.selected.awaitFirst { it?.playerId == DevWorld.LIVING_ROOM }
        suspend fun awaitBedroom(playing: Boolean) = speaker.speakerRows.awaitFirst { rows ->
            rows.any { it.player.playerId == DevWorld.BEDROOM && it.canPlayPause && it.isPlaying == playing }
        }
        awaitBedroom(playing = false)
        speaker.playPauseSpeaker(DevWorld.BEDROOM)
        awaitBedroom(playing = true)
        speaker.playPauseSpeaker(DevWorld.BEDROOM)
        val rows = awaitBedroom(playing = false).associateBy { it.player.playerId }
        assertTrue(rows.getValue(DevWorld.LIVING_ROOM).isPlaying)
        assertFalse(rows.getValue(DevWorld.KITCHEN).canPlayPause)
        assertEquals(DevWorld.LIVING_ROOM, speaker.selected.value?.playerId)
    }

    @Test
    fun aStoppedSpeakerGoesOnWhereItWas() = devTest { stopsAndGoesOn() }

    @Test
    fun from211AStoppedSpeakerGoesOnWhereItWas() = devTest { stopsAndGoesOn(newer.value) }

    private suspend fun stopsAndGoesOn(on: DevServer = server) {
        signIn(on)
        speaker.selected.awaitFirst { it?.playerId == DevWorld.LIVING_ROOM }
        suspend fun awaitLiving(state: PlaybackState) = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.state == state }.getValue(DevWorld.LIVING_ROOM)
        speaker.speakerRows.awaitFirst { rows -> rows.any { it.player.playerId == DevWorld.LIVING_ROOM && it.stops == StopReach.SPEAKER } }
        val before = awaitLiving(PlaybackState.PLAYING)
        assertEquals("Living Room", speaker.stopSpeaker(DevWorld.LIVING_ROOM)?.name)
        val stopped = awaitLiving(PlaybackState.IDLE)
        assertEquals(before.itemCount, stopped.itemCount)
        assertEquals(before.currentItem?.queueItemId, stopped.currentItem?.queueItemId)
        val now = speaker.nowPlaying.awaitFirst { it?.isPlaying == false }!!
        assertFalse(now.isStarting)
        assertNull(now.stops)
        assertNull(speaker.stopSpeaker(DevWorld.LIVING_ROOM))
        speaker.playPause()
        val resumed = awaitLiving(PlaybackState.PLAYING)
        assertEquals(stopped.currentItem?.queueItemId, resumed.currentItem?.queueItemId)
        assertEquals(stopped.elapsedTime, resumed.elapsedTime)
    }

    @Test
    fun aMembersStopEndsItsWholeGroup() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.KITCHEN))
        val rows = speaker.speakerRows.awaitFirst { rows -> rows.count { it.stops == StopReach.GROUP } == 2 }
        assertEquals(setOf(DevWorld.LIVING_ROOM, DevWorld.KITCHEN), rows.filter { it.stops == StopReach.GROUP }.map { it.player.playerId }.toSet())
        assertEquals(Stopped("Living Room", StopReach.GROUP), speaker.stopSpeaker(DevWorld.KITCHEN))
        val after = players.players.awaitFirst { all -> all.filter { it.playerId in listOf(DevWorld.LIVING_ROOM, DevWorld.KITCHEN) }.all { it.playbackState == PlaybackState.IDLE } }
        assertEquals(DevWorld.LIVING_ROOM, after.single { it.playerId == DevWorld.KITCHEN }.syncedTo)
    }

    @Test
    fun aStopIsToldBySpeakersFirstAndFrom211EndsTheSleepTimer() = listOf(true, false).forEach { is210 ->
        val told = mutableListOf<String>()
        val world = DevWorld(is210 = is210) { event -> told += event.getValue("event").jsonPrimitive.content }
        world.sleepTimerSet(DevWorld.LIVING_ROOM, seconds = 600, mode = null)
        told.clear()
        world.playerStop(DevWorld.LIVING_ROOM)
        assertEquals(listOf("player_updated", "queue_updated"), told.takeLast(2))
        assertEquals(is210, world.sleepTimerGet(DevWorld.LIVING_ROOM) != JsonNull)
        told.clear()
        world.playerStop(DevWorld.LIVING_ROOM)
        assertEquals(emptyList(), told)
    }

    @Test
    fun aSpeakerIsRenamedAndPlaysOneChannel() = devTest { renamesAndSetsChannels() }

    @Test
    fun from211ASpeakerIsRenamedAndPlaysOneChannel() = devTest { renamesAndSetsChannels(newer.value) }

    private suspend fun renamesAndSetsChannels(on: DevServer = server) {
        signIn(on)
        val settings = speakerSettings()
        assertTrue(settings.rename(DevWorld.LIVING_ROOM, "Lounge"))
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.name == "Lounge" }
        speaker.nowPlaying.awaitFirst { it?.speakerName == "Lounge" }

        assertEquals(ChannelSetting(OutputChannels.STEREO), settings.outputChannels(DevWorld.LIVING_ROOM))
        assertEquals(ChannelSetting(OutputChannels.LEFT), settings.setOutputChannels(DevWorld.LIVING_ROOM, OutputChannels.LEFT))
        assertEquals(ChannelSetting(OutputChannels.LEFT), settings.outputChannels(DevWorld.LIVING_ROOM))
        assertEquals(ChannelSetting(OutputChannels.STEREO), settings.outputChannels(DevWorld.BEDROOM))
        assertNull(settings.outputChannels(DevWorld.LIGHT))
        assertEquals(999, errorCodeOf { settings.rename("no-such-speaker", "Attic") })
    }

    @Test
    fun theSpeakersConfigTellsOnlyOfWhatChanged() {
        fun eventsOf(is210: Boolean, vararg values: Pair<String, String>): List<Pair<String, String>> {
            val events = mutableListOf<JsonObject>()
            val world = DevWorld(is210 = is210, emit = events::add)
            world.playerConfigSave(DevWorld.KITCHEN, JsonObject(values.associate { (key, value) -> key to JsonPrimitive(value) }))
            return events.map { it.getValue("event").jsonPrimitive.content to it.getValue("object_id").jsonPrimitive.content }
        }
        val ofOutput = "dev-kitchen-protocol||protocol||output_channels"
        listOf(true, false).forEach { is210 ->
            assertEquals(listOf("player_updated" to DevWorld.KITCHEN, "player_config_updated" to DevWorld.KITCHEN), eventsOf(is210, "name" to "Galley"))
            assertEquals(emptyList(), eventsOf(is210, "output_channels" to "stereo", "no_such_setting" to "1"))
        }
        assertEquals(listOf("player_config_updated" to "dev-kitchen-protocol"), eventsOf(is210 = true, ofOutput to "left"))
        assertEquals(listOf("player_config_updated" to DevWorld.KITCHEN), eventsOf(is210 = false, ofOutput to "left"))
    }

    @Test
    fun theNameInMusicAssistantWinsOverTheOneASpeakerBrings() = devTest {
        signIn()
        val settings = speakerSettings()
        settings.replaceHeldName(DevWorld.KITCHEN, "Pantry")
        server.world.registerAs(DevWorld.KITCHEN, "Scullery")
        players.awaitPlayer(DevWorld.KITCHEN) { it.name == "Scullery" }

        settings.rename(DevWorld.KITCHEN, "Galley")
        players.awaitPlayer(DevWorld.KITCHEN) { it.name == "Galley" }
        server.world.registerAs(DevWorld.KITCHEN, "Larder")
        assertEquals("Galley", nameNow(DevWorld.KITCHEN))
        settings.replaceHeldName(DevWorld.KITCHEN, "Larder")
        players.awaitPlayer(DevWorld.KITCHEN) { it.name == "Larder" }

        players.saveConfig(DevWorld.KITCHEN, mapOf("name" to "Galley"))
        players.saveConfig(DevWorld.KITCHEN, mapOf("name" to ""))
        assertEquals("Larder", nameNow(DevWorld.KITCHEN))
    }

    private suspend fun nameNow(playerId: String) =
        decodeList<Player>(client.call("players/all")).single { it.playerId == playerId }.name

    private fun speakerSettings() = SpeakerSettings(players, queues, MutableStateFlow(null), session, scope)

    @Test
    fun aSpeakerIsRemovedTurnedOffAndAddedAgain() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.BEDROOM))
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.size == 2 }
        server.world.removePlayer(DevWorld.BEDROOM)
        players.players.awaitFirst { list -> list.none { it.playerId == DevWorld.BEDROOM } }
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.isEmpty() }
        assertEquals(10, errorCodeOf { queues.playIndex(DevWorld.BEDROOM, "0") })
        server.world.addPlayer(DevWorld.BEDROOM)
        players.awaitPlayer(DevWorld.BEDROOM) { it.available }
        queues.queues.awaitFirst { it[DevWorld.BEDROOM]?.itemCount == 0 }

        assertFalse(players.isDisabled(DevWorld.KITCHEN))
        server.world.disablePlayer(DevWorld.KITCHEN)
        players.awaitPlayer(DevWorld.KITCHEN) { !it.available }
        assertTrue(players.isDisabled(DevWorld.KITCHEN))
        assertFalse(players.isDisabled("no-such-speaker"))
        server.world.addPlayer(DevWorld.KITCHEN)
        players.awaitPlayer(DevWorld.KITCHEN) { it.available }
        assertFalse(players.isDisabled(DevWorld.KITCHEN))
    }

    @Test
    fun aMusicServiceThatIsUnloadedLosesItsName() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names
        names.awaitFirst { it.nameOf(SOUNDCLOUD) != null }
        server.unloadProvider(SOUNDCLOUD)
        names.awaitFirst { it.nameOf(SOUNDCLOUD) == null && it.nameOf(FILES) != null }
        server.loadProvider(SOUNDCLOUD)
        names.awaitFirst { it.nameOf(SOUNDCLOUD) != null }
    }

    @Test
    fun from211ANewHomeLayoutIsToldToItsUser() = devTest {
        fun hiding(vararg rows: String) = buildJsonObject { put("hidden", JsonArray(rows.map { JsonPrimitive(rowUri(it)) })) }
        val newer = DevServer(0, serverVersion = "2.11.1")
        withServer(newer) { client ->
            val library = LibraryRepository(client)
            val rows = HomeRows(client)::read
            assertTrue(rows().any { it.itemId == "random_artists" })
            coroutineScope {
                val told = async(start = CoroutineStart.UNDISPATCHED) { client.events.first { it.event == "user_updated" } }
                newer.saveHomeLayout(DEV_GUEST_USERNAME, hiding("recently_played"))
                newer.saveHomeLayout(DEV_USERNAME, hiding("random_artists"))
                assertEquals("casaamp-dev-demo", told.await().objectId)
            }
            assertTrue(rows().let { shown -> shown.none { it.itemId == "random_artists" } && shown.any { it.itemId == "recently_played" } })
        }
    }

    @Test
    fun aSpeakerThatPlaysAlongHasNoTransportOfItsOwnUntilItIsGivenMusic() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.BEDROOM))
        players.awaitPlayer(DevWorld.BEDROOM) { it.syncedTo == DevWorld.LIVING_ROOM }
        listOf<suspend (String) -> Unit>(queues::next, queues::previous, { queues.seek(it, 5) }, { queues.skip(it, 5) })
            .forEach { command -> assertEquals(12, errorCodeOf { command(DevWorld.BEDROOM) }) }
        queues.playMedia(DevWorld.BEDROOM, listOf("library://album/6"), PlayOption.REPLACE, startItem = null)
        players.awaitPlayer(DevWorld.BEDROOM) { it.syncedTo == null && it.playbackState == PlaybackState.PLAYING }
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.isEmpty() }
    }

    @Test
    fun aSpeakerThatIsNotThereOnlyRefusesMusic() = devTest {
        signIn()
        players.setVolume(DevWorld.OFFICE, 10)
        assertEquals(10, errorCodeOf { queues.playMedia(DevWorld.OFFICE, listOf("library://album/6"), PlayOption.REPLACE, startItem = null) })
        assertEquals(10, errorCodeOf { queues.playPause(DevWorld.OFFICE) })
    }

    @Test
    fun aUserControlsOnlyTheSpeakersItSees() = devTest {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(baseUrl, DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD))
        listOf<suspend () -> Unit>({ queues.next(DevWorld.LIVING_ROOM) }, { players.setVolume(DevWorld.LIVING_ROOM, 5) })
            .forEach { command -> assertEquals(22, errorCodeOf(command)) }
        queues.next(DevWorld.BEDROOM)
    }

    @Test
    fun aPausedQueueStopsAfterHalfAMinuteAndGoesOnWhereItWas() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        now += 10
        world.queuePause(DevWorld.LIVING_ROOM)
        val paused = queueOf(world, DevWorld.LIVING_ROOM)
        now += 29
        world.tick()
        assertEquals(paused, queueOf(world, DevWorld.LIVING_ROOM))
        now += 1
        world.tick()
        val stopped = queueOf(world, DevWorld.LIVING_ROOM)
        assertEquals(PlaybackState.IDLE, stopped.state)
        assertEquals(paused.currentItem?.streamDetails?.copy(audioProcessing = null), stopped.currentItem?.streamDetails)
        world.queueResume(DevWorld.LIVING_ROOM)
        val resumed = queueOf(world, DevWorld.LIVING_ROOM)
        assertEquals(PlaybackState.PLAYING, resumed.state)
        assertEquals(paused.currentItem?.streamDetails, resumed.currentItem?.streamDetails)
        assertEquals(paused.currentItem?.queueItemId, resumed.currentItem?.queueItemId)
        assertEquals(10.0, resumed.positionAt(now), 0.001)
    }

    @Test
    fun aQueueThatEndedStartsOverOrGoesOnWithWhatIsAdded() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        fun kitchen() = queueOf(world, DevWorld.KITCHEN)
        fun play(option: String, trackId: Int) = world.playMedia(DevWorld.KITCHEN, JsonPrimitive("library://track/$trackId"), option, startItem = null)
        fun playToTheEnd() {
            now += 100
            world.tick()
            assertEquals(PlaybackState.IDLE, kitchen().state)
        }
        play("replace", 1)
        play("add", 2)
        playToTheEnd()
        assertEquals(1, kitchen().currentIndex)
        world.queueNext(DevWorld.KITCHEN)
        assertEquals(PlaybackState.IDLE, kitchen().state)
        world.queuePlayPause(DevWorld.KITCHEN)
        assertEquals(0, kitchen().currentIndex)
        playToTheEnd()
        play("add", 3)
        assertEquals(2 to PlaybackState.IDLE, kitchen().let { it.currentIndex to it.state })
        world.queuePlayPause(DevWorld.KITCHEN)
        playToTheEnd()
        play("next", 4)
        assertEquals(1 to 0, kitchen().let { it.itemCount to it.currentIndex })
    }

    @Test
    fun previousStartsTheTrackAgainOnceItHasPlayedForAWhile() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        now += 6
        world.queuePrevious(DevWorld.LIVING_ROOM)
        assertEquals(3, queueOf(world, DevWorld.LIVING_ROOM).currentIndex)
        now += 4
        world.queuePrevious(DevWorld.LIVING_ROOM)
        assertEquals(2, queueOf(world, DevWorld.LIVING_ROOM).currentIndex)
    }

    @Test
    fun turningShuffleOffPutsTheTracksBackInOrder() = devTest {
        signIn()
        val before = queueItems(DevWorld.LIVING_ROOM).map { it.queueItemId }
        queues.setShuffle(DevWorld.LIVING_ROOM, true)
        val shuffled = queueItems(DevWorld.LIVING_ROOM).map { it.queueItemId }
        assertNotEquals(before, shuffled)
        assertEquals(before.toSet(), shuffled.toSet())
        queues.setShuffle(DevWorld.LIVING_ROOM, false)
        assertEquals(before, queueItems(DevWorld.LIVING_ROOM).map { it.queueItemId })
    }

    @Test
    fun aMoveOutOfTheQueueChangesNothingAndAnUnknownItemIsRefused() = devTest {
        signIn()
        val before = queueItems(DevWorld.LIVING_ROOM).map { it.queueItemId }
        queues.moveItem(DevWorld.LIVING_ROOM, before.last(), 5)
        queues.moveItem(DevWorld.LIVING_ROOM, before[5], -4)
        assertEquals(before, queueItems(DevWorld.LIVING_ROOM).map { it.queueItemId })
        assertEquals(999, errorCodeOf { queues.moveItem(DevWorld.LIVING_ROOM, before.first(), 1) })
        listOf<suspend () -> Unit>(
            { queues.moveItem(DevWorld.LIVING_ROOM, "gone", 1) },
            { queues.deleteItem(DevWorld.LIVING_ROOM, "gone") },
            { queues.playIndex(DevWorld.LIVING_ROOM, "gone") },
        ).forEach { command -> assertEquals(3, errorCodeOf(command)) }
    }

    @Test
    fun nextAdvancesTheCurrentItem() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.hasQueue == true }
        val before = queues.queues.value.getValue(DevWorld.LIVING_ROOM)
        val expected = queueItems(DevWorld.LIVING_ROOM)[before.currentIndex!! + 1]
        speaker.next()
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.currentItem?.queueItemId == expected.queueItemId }
        val after = speaker.nowPlaying.awaitFirst { it?.title == expected.title }!!
        assertTrue(after.isPlaying)
    }

    @Test
    fun removeAndMoveChangeTheQueueList() = devTest {
        signIn()
        speaker.watchQueue(true)
        val list = speaker.queueList.awaitFirst { it?.items?.size == 14 }!!
        val current = list.items.indexOfFirst { it.queueItemId == list.currentItemId }
        val removed = list.items[current + 2]
        speaker.remove(removed.queueItemId)
        val afterRemove = speaker.queueList.awaitFirst { it?.items?.size == 13 }!!
        assertTrue(afterRemove.items.none { it.queueItemId == removed.queueItemId })
        val moved = afterRemove.items[current + 5]
        speaker.move(moved.queueItemId, -2)
        val afterMove = speaker.queueList.awaitFirst { list ->
            list?.items?.getOrNull(current + 3)?.queueItemId == moved.queueItemId
        }!!
        assertEquals(13, afterMove.total)
        speaker.playNext(afterMove.items.last().queueItemId)
        speaker.queueList.awaitFirst { it?.items?.getOrNull(current + 1)?.queueItemId == afterMove.items.last().queueItemId }
    }

    @Test
    fun volumeChangeComesBackAsAnEvent() = devTest {
        signIn()
        val before = players.players.awaitFirst { list -> list.any { it.playerId == DevWorld.BEDROOM } }
            .single { it.playerId == DevWorld.BEDROOM }.volumeLevel!!
        client.call(
            "players/cmd/volume_set",
            buildJsonObject {
                put("player_id", DevWorld.BEDROOM)
                put("volume_level", before + 10)
            },
        )
        players.players.awaitFirst { list -> list.any { it.playerId == DevWorld.BEDROOM && it.volumeLevel == before + 10 } }
    }

    @Test
    fun delayedEventsFollowTheReply() = devTest {
        val waits = Channel<Long>(Channel.UNLIMITED)
        val due = CompletableDeferred<Unit>()
        withServer(DevServer(0, eventDelayMillis = 400, wait = { waits.send(it); due.await() })) { client ->
            coroutineScope {
                val told = async(start = CoroutineStart.UNDISPATCHED) { client.events.first { it.event == "player_updated" && it.objectId == DevWorld.BEDROOM } }
                client.call("players/cmd/volume_set", buildJsonObject { put("player_id", DevWorld.BEDROOM); put("volume_level", 70) })
                assertEquals(400, waits.receive())
                client.call("time")
                assertFalse(told.isCompleted)
                due.complete(Unit)
                told.await()
            }
        }
    }

    @Test
    fun aChangedSpeakerIsToldOnceAndAfterTheReply() = devTest {
        val names = signedInSocket {
            request("3", "player_queues/play_media") {
                put("queue_id", DevWorld.LIVING_ROOM)
                put("media", "library://album/6")
            }
            request("4", "time")
            receiveUntil("4").map { it["event"]?.jsonPrimitive?.content ?: "reply" }
        }
        assertEquals(listOf("queue_items_updated", "queue_updated", "queue_updated", "queue_time_updated", "reply", "player_updated", "reply"), names)
    }

    @Test
    fun musicThatIsSlowToStartHoldsUpNothingElse() = devTest {
        val started = CompletableDeferred<Unit>()
        withServer(DevServer(0, beforePlayback = { started.await() })) { client ->
            coroutineScope {
                fun nextUpdate(event: String, playerId: String) =
                    async(start = CoroutineStart.UNDISPATCHED) { client.events.first { it.event == event && it.objectId == playerId } }
                val playing = nextUpdate("queue_updated", DevWorld.KITCHEN)
                val louder = nextUpdate("player_updated", DevWorld.BEDROOM)
                val reply = async(start = CoroutineStart.UNDISPATCHED) {
                    client.call("player_queues/play_media", buildJsonObject { put("queue_id", DevWorld.KITCHEN); put("media", "library://album/6") })
                }
                client.call("players/cmd/volume_set", buildJsonObject { put("player_id", DevWorld.BEDROOM); put("volume_level", 70) })
                louder.await()
                assertFalse(reply.isCompleted || playing.isCompleted)
                started.complete(Unit)
                playing.await()
                reply.await()
            }
        }
    }

    @Test
    fun switchingMusicKeepsWhatIsHeardThenWaitsAndThenGoesOn() = devTest {
        val found = CompletableDeferred<Unit>()
        val asked = MutableStateFlow(emptyList<String>())
        val slow = DevServer(0, bufferSeconds = 1.0, beforePlayback = { command -> asked.update { it + command }; found.await() }).apply { start() }
        try {
            signIn(slow)
            val before = speaker.nowPlaying.awaitFirst { it?.isHeard == true && it.hasQueue }!!
            coroutineScope {
                repeat(3) { launch { speaker.playMedia(listOf("library://track/5", "library://track/6"), PlayOption.REPLACE) } }
                asked.awaitFirst { it.isNotEmpty() }
                speaker.askedMusic.awaitFirst { it != null }
                assertEquals(before, speaker.nowPlaying.value)
                found.complete(Unit)
                val named = speaker.nowPlaying.awaitFirst { it?.title != before.title }!!
                assertTrue(named.isStarting && !named.isHeard)
                assertEquals(0.0, speaker.position())
            }
            speaker.nowPlaying.awaitFirst { it?.isHeard == true }
            assertEquals(listOf("player_queues/play_media"), asked.value)
            assertNull(speaker.askedMusic.awaitFirst { it == null })
        } finally {
            slow.stop()
        }
    }

    @Test
    fun anOrdinarySkipIsHeardWithinTheGrace() = devTest {
        signIn()
        val before = speaker.nowPlaying.awaitFirst { it?.isHeard == true && it.hasQueue }!!
        val seen = MutableStateFlow(emptyList<Boolean>())
        val watching = scope.launch(Dispatchers.Unconfined) { speaker.nowPlaying.collect { now -> now?.let { seen.update { all -> all + it.showsStarting } } } }
        speaker.next()
        speaker.nowPlaying.awaitFirst { it?.title != before.title && it?.isStarting == true }
        val named = TimeSource.Monotonic.markNow()
        speaker.nowPlaying.awaitFirst { it?.isHeard == true }
        println("an ordinary skip was heard after ${named.elapsedNow()}")
        watching.cancel()
        assertFalse(seen.value.any { it })
    }

    @Test
    fun aPausedSpeakerThatGoesOnShowsNoWait() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.isHeard == true && it.hasQueue }
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == false }
        val seen = MutableStateFlow(emptyList<Boolean>())
        val watching = scope.launch(Dispatchers.Unconfined) { speaker.nowPlaying.collect { now -> now?.let { seen.update { all -> all + it.showsStarting } } } }
        val pressed = TimeSource.Monotonic.markNow()
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isHeard == true }
        println("a resume was heard after ${pressed.elapsedNow()}")
        watching.cancel()
        assertFalse(seen.value.any { it })
    }

    @Test
    fun aStoppedSpeakerGoesFromTheWaitStraightToPlaying() = devTest { followStarts(server, presses = 20) }

    @Test
    fun aStoppedSpeakerWaitsForAStartThatIsToldLate() = devTest {
        val late = DevServer(0, eventDelayMillis = 100).apply { start() }
        try {
            followStarts(late, presses = 5)
        } finally {
            late.stop()
        }
    }

    private suspend fun followStarts(on: DevServer, presses: Int) {
        signIn(on)
        speaker.nowPlaying.awaitFirst { it?.isHeard == true && it.hasQueue }
        repeat(presses) { press ->
            speaker.playPause()
            speaker.nowPlaying.awaitFirst { it?.isPlaying == false && !it.isStarting }
            val seen = MutableStateFlow(emptyList<String>())
            val watching = scope.launch(Dispatchers.Unconfined) {
                speaker.nowPlaying.collect { now -> now?.let { seen.update { all -> all + if (it.isStarting) "waits" else if (it.isPlaying) "plays" else "stopped" } } }
            }
            speaker.playPause()
            speaker.nowPlaying.awaitFirst { it?.isHeard == true }
            watching.cancel()
            assertFalse("stopped" in seen.value.dropWhile { it == "stopped" }, "press $press: ${seen.value}")
        }
    }

    @Test
    fun groupingKitchenWithLivingRoom() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM }
        speaker.toggleGroup(DevWorld.LIVING_ROOM, speaker.awaitChoice(DevWorld.KITCHEN, Membership.OUT))
        val grouped = players.players.awaitFirst { list ->
            list.any { it.playerId == DevWorld.KITCHEN && it.syncedTo == DevWorld.LIVING_ROOM }
        }
        assertEquals(listOf(DevWorld.LIVING_ROOM, DevWorld.KITCHEN), grouped.single { it.playerId == DevWorld.LIVING_ROOM }.groupMembers)
        val kitchen = grouped.single { it.playerId == DevWorld.KITCHEN }
        assertEquals(DevWorld.LIVING_ROOM, kitchen.activeSource)
        assertEquals(PlaybackState.PLAYING, kitchen.playbackState)
        speaker.toggleGroup(DevWorld.LIVING_ROOM, speaker.awaitChoice(DevWorld.KITCHEN, Membership.IN))
        val ungrouped = players.players.awaitFirst { list ->
            list.any { it.playerId == DevWorld.KITCHEN && it.syncedTo == null }
        }
        assertEquals(emptyList(), ungrouped.single { it.playerId == DevWorld.LIVING_ROOM }.groupMembers)
    }

    @Test
    fun theGroupsVolumeMovesEveryMember() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        val alone = speaker.group.awaitFirst { it != null }!!
        assertNull(alone.volume)
        speaker.toggleGroup(DevWorld.LIVING_ROOM, speaker.awaitChoice(DevWorld.KITCHEN, Membership.OUT))
        speaker.group.awaitFirst { it?.volume == 35 }
        repeat(3) { speaker.stepGroupVolume(up = true) }
        speaker.group.awaitFirst { it?.volume == 44 }
        assertTrue(players.awaitPlayer(DevWorld.KITCHEN) { it.volumeLevel != 20 }.volumeLevel!! in 21..40)
    }

    @Test
    fun aVolumeStepMovesOneSpeakerOrTheWholeGroupAsTheAppGuesses() = devTest { stepsAsTheAppGuesses(server) }

    @Test
    fun from211AVolumeStepMovesOneSpeakerOrTheWholeGroupAsTheAppGuesses() = devTest { stepsAsTheAppGuesses(newer.value) }

    private suspend fun stepsAsTheAppGuesses(on: DevServer) {
        fun level(id: String) = on.world.players(true).jsonArray.map { it.jsonObject }
            .single { it.getValue("player_id").jsonPrimitive.content == id }.getValue("volume_level").jsonPrimitive.int
        val both = listOf(DevWorld.LIVING_ROOM, DevWorld.KITCHEN)
        signIn(on)
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.volumeLevel == 35 && it.muteControl == "native" }
        players.stepVolume(DevWorld.LIVING_ROOM, up = true)
        players.stepVolume(DevWorld.KITCHEN, up = false)
        assertEquals(listOf(38, 18), both.map(::level))
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.KITCHEN))
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.size == 2 }
        players.stepGroupVolume(DevWorld.LIVING_ROOM, up = true)
        assertEquals(41, level(DevWorld.LIVING_ROOM))
        assertEquals(both.map(::level), both.map { id -> players.players.value.single { it.playerId == id }.volumeLevel })
        players.setGroupMuted(DevWorld.LIVING_ROOM, true)
        both.forEach { id -> players.awaitPlayer(id) { it.volumeMuted == true } }
        players.stepVolume(DevWorld.OFFICE, up = true)
        assertEquals(40, level(DevWorld.OFFICE), "it is not there")
    }

    @Test
    fun aSpeakerThatPlaysAlongCanGroupWithNoneAndMovesBetweenGroups() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.KITCHEN))
        players.awaitPlayer(DevWorld.KITCHEN) { it.syncedTo == DevWorld.LIVING_ROOM && it.canGroupWith.isEmpty() }
        players.awaitPlayer(DevWorld.BEDROOM) { it.canGroupWith == listOf(DevWorld.KITCHEN, DevWorld.GARAGE) }
        players.setMembers(DevWorld.BEDROOM, add = listOf(DevWorld.KITCHEN))
        players.awaitPlayer(DevWorld.KITCHEN) { it.syncedTo == DevWorld.BEDROOM }
        players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.isEmpty() && it.canGroupWith == listOf(DevWorld.KITCHEN, DevWorld.GARAGE) }
        players.setMembers(DevWorld.BEDROOM, remove = listOf(DevWorld.KITCHEN))
        players.awaitPlayer(DevWorld.KITCHEN) { it.syncedTo == null && it.canGroupWith == listOf(DevWorld.LIVING_ROOM, DevWorld.BEDROOM) }
    }

    @Test
    fun aSpeakerThatCannotJoinIsLeftOutWithoutAnError() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.OFFICE, DevWorld.SHOWN_WEB_PLAYER, DevWorld.BEDROOM))
        val leader = players.awaitPlayer(DevWorld.LIVING_ROOM) { it.groupMembers.isNotEmpty() }
        assertEquals(listOf(DevWorld.LIVING_ROOM, DevWorld.BEDROOM), leader.groupMembers)
        assertEquals(9, errorCodeOf { players.setMembers(DevWorld.SHOWN_WEB_PLAYER, add = listOf(DevWorld.KITCHEN)) })
    }

    @Test
    fun aGroupGoesOnWithoutItsLeader() = devTest {
        signIn()
        players.setMembers(DevWorld.LIVING_ROOM, add = listOf(DevWorld.KITCHEN, DevWorld.BEDROOM))
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.state == PlaybackState.PLAYING }
        players.setMembers(DevWorld.LIVING_ROOM, remove = listOf(DevWorld.LIVING_ROOM))
        val moved = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == 0 }
        val heir = players.players.awaitFirst { all -> all.any { it.groupMembers.size == 2 && DevWorld.LIVING_ROOM !in it.groupMembers } }.first { it.groupMembers.size == 2 }
        assertEquals(setOf(DevWorld.KITCHEN, DevWorld.BEDROOM), heir.groupMembers.toSet())
        assertEquals(PlaybackState.IDLE, moved.getValue(DevWorld.LIVING_ROOM).state)
        assertEquals(14, queues.queues.awaitFirst { it[heir.playerId]?.state == PlaybackState.PLAYING }.getValue(heir.playerId).itemCount)
    }

    @Test
    fun aGroupThatIsIdleEndsWithItsLeader() = devTest {
        signIn()
        players.setMembers(DevWorld.KITCHEN, add = listOf(DevWorld.LIVING_ROOM))
        players.players.awaitFirst { all -> all.any { it.syncedTo == DevWorld.KITCHEN } }
        players.setMembers(DevWorld.KITCHEN, remove = listOf(DevWorld.KITCHEN))
        players.players.awaitFirst { all -> all.isNotEmpty() && all.all { it.syncedTo == null && it.groupMembers.isEmpty() } }
    }

    @Test
    fun transferMovesTheQueue() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
        // moveQueueTo does nothing for a speaker it does not list yet.
        speaker.speakers.awaitFirst { list -> list.any { it.playerId == DevWorld.KITCHEN } }
        speaker.moveQueueTo(DevWorld.KITCHEN)
        val moved = queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.itemCount == 14 && it[DevWorld.LIVING_ROOM]?.itemCount == 0 }
        assertEquals(PlaybackState.PLAYING, moved.getValue(DevWorld.KITCHEN).state)
        assertEquals(PlaybackState.IDLE, moved.getValue(DevWorld.LIVING_ROOM).state)
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.KITCHEN && it.isPlaying }
        assertEquals(14, queueItems(DevWorld.KITCHEN).size)
    }

    @Test
    fun httpLoginAnswersLikeTheServer() = devTest {
        suspend fun login(password: String) = http.post("$baseUrl/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("provider_id", "builtin")
                    put("credentials", buildJsonObject { put("username", DEV_USERNAME); put("password", password) })
                    put("device_name", "CasaAmp on test")
                }.toString()
            )
        }
        fun io.ktor.client.statement.HttpResponse.assertCors(methods: String) {
            assertEquals("*", headers["Access-Control-Allow-Origin"])
            assertEquals(methods, headers["Access-Control-Allow-Methods"])
            assertEquals("Content-Type, Authorization", headers["Access-Control-Allow-Headers"])
        }

        val accepted = login(DEV_PASSWORD)
        assertEquals(HttpStatusCode.OK, accepted.status)
        accepted.assertCors("POST, OPTIONS")
        val body = maJson.parseToJsonElement(accepted.bodyAsText()).jsonObject
        assertTrue(body.getValue("success").jsonPrimitive.boolean)
        assertEquals(DEV_USERNAME, body.getValue("user").jsonObject.getValue("username").jsonPrimitive.content)
        val token = body.getValue("token").jsonPrimitive.content

        session.start()
        assertEquals(SignInResult.Success, session.signInWithToken(baseUrl, DEV_SERVER_ID, token))
        assertEquals(DEV_USERNAME, (session.state.value as SessionState.Ready).username)

        val refused = login("nope")
        assertEquals(HttpStatusCode.Unauthorized, refused.status)
        refused.assertCors("POST, OPTIONS")
        assertFalse(maJson.parseToJsonElement(refused.bodyAsText()).jsonObject.getValue("success").jsonPrimitive.boolean)

        val notJson = http.post("$baseUrl/auth/login") { contentType(ContentType.Application.Json); setBody("[1]") }
        assertEquals(HttpStatusCode.BadRequest, notJson.status)

        val preflight = http.options("$baseUrl/auth/login") {
            header("Origin", "http://192.0.2.10:41234")
            header("Access-Control-Request-Method", "POST")
            header("Access-Control-Request-Headers", "content-type")
        }
        assertEquals(HttpStatusCode.OK, preflight.status)
        preflight.assertCors("GET, POST, OPTIONS")
        assertEquals("86400", preflight.headers["Access-Control-Max-Age"])
    }

    @Test
    fun imageproxyServesPngAndRejectsBadSize() = devTest {
        signIn()
        val proxyId = queueItems(DevWorld.LIVING_ROOM).first().image!!.proxyId!!
        val png = http.get("$baseUrl/imageproxy/$proxyId?size=256")
        assertEquals(HttpStatusCode.OK, png.status)
        assertEquals(ContentType.Image.PNG, png.contentType()?.withoutParameters())
        val image = ImageIO.read(ByteArrayInputStream(png.readRawBytes()))
        assertEquals(256, image.width)
        assertEquals(256, image.height)
        assertEquals(HttpStatusCode.BadRequest, http.get("$baseUrl/imageproxy/$proxyId?size=100").status)
        assertEquals(HttpStatusCode.BadRequest, http.get("$baseUrl/imageproxy/abc123?size=256").status)
        assertEquals(HttpStatusCode.NotFound, http.get("$baseUrl/imageproxy/${"0".repeat(64)}?size=256").status)
    }

    @Test
    fun tracksFiveToEightHaveTheTestCovers() = devTest {
        signIn()
        val items = queueItems(DevWorld.LIVING_ROOM)
        suspend fun cover(track: Int) =
            ImageIO.read(ByteArrayInputStream(http.get("$baseUrl/imageproxy/${items[track - 1].image!!.proxyId}?size=256").readRawBytes()))
        assertEquals(0xFFFFFF, cover(5).getRGB(2, 2) and 0xFFFFFF)
        assertEquals(0x000000, cover(6).getRGB(2, 2) and 0xFFFFFF)
        val rings = cover(7)
        assertTrue((0 until 256).map { rings.getRGB(it, 100) and 0xFFFFFF }.toSet().size > 8)
    }

    @Test
    fun theArtworkLikeCoversAreServedAndTheArtistPhotosAreWide() = devTest {
        signIn()
        val artists = library.library(LibraryKind.ARTISTS, 0, 30).items.associateBy { it.name }
        val photo = ImageIO.read(ByteArrayInputStream(http.get("$baseUrl/imageproxy/${artists.getValue("Oskar Vellmond").art!!.proxyId}?size=512").readRawBytes()))
        assertEquals(512, photo.width)
        assertEquals(288, photo.height)
        val group = ImageIO.read(ByteArrayInputStream(http.get("$baseUrl/imageproxy/${artists.getValue("Corvin Ashgrove Trio").art!!.proxyId}?size=512").readRawBytes()))
        assertEquals(512 to 288, group.width to group.height)
        val albums = library.library(LibraryKind.ALBUMS, 0, 100).items.associateBy { it.name }
        val poster = ImageIO.read(ByteArrayInputStream(http.get("$baseUrl/imageproxy/${albums.getValue("Hollow Gardens").art!!.proxyId}?size=256").readRawBytes()))
        assertEquals(0xF6EED8, poster.getRGB(4, 4) and 0xFFFFFF)
    }

    @Test
    fun infoReturnsTheHello() = devTest {
        val info = maJson.parseToJsonElement(http.get("$baseUrl/info").bodyAsText()).jsonObject
        assertEquals("2.10.16", info.getValue("server_version").jsonPrimitive.content)
        assertEquals("CasaAmp Dev", info.getValue("name").jsonPrimitive.content)
    }

    @Test
    fun commandBeforeAuthIsRejectedWith20() = devTest {
        val connected = connectWithoutAuth()
        assertEquals(20, errorCodeOf { client.call("players/all", on = connected) })
        assertTrue(client.call("time", on = connected)!!.jsonPrimitive.content.toDouble() > 0)
    }

    @Test
    fun wrongTokenIsRejectedWith23() = devTest {
        val connected = connectWithoutAuth()
        assertEquals(23, errorCodeOf { client.call("auth", buildJsonObject { put("token", "not-a-dev-token") }, on = connected) })
    }

    @Test
    fun tokensFromAnotherTokenEpochAreRejected() = devTest {
        val connected = connectWithoutAuth()
        val login = buildJsonObject {
            put("username", "demo")
            put("password", "demo")
        }
        val token = client.call("auth/login", login, on = connected)!!.jsonObject.getValue("access_token").jsonPrimitive.content
        withServer(DevServer(0, tokenEpoch = "2")) { otherClient ->
            assertEquals(23, errorCodeOf { otherClient.call("auth", buildJsonObject { put("token", token) }) })
        }
    }

    @Test
    fun theGuestSeesOnlyItsOwnSpeakersAndHasAnAvatar() = devTest {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(baseUrl, DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD))
        assertEquals(setOf(DevWorld.BEDROOM, DevWorld.KITCHEN), players.players.awaitFirst { it.isNotEmpty() }.map { it.playerId }.toSet())
        assertEquals(setOf(DevWorld.BEDROOM, DevWorld.KITCHEN), queues.queues.awaitFirst { it.isNotEmpty() }.keys)
        val guest = session.accounts.value.single()
        assertEquals("Marlo Quist", guest.name)
        assertEquals(HttpStatusCode.OK, http.get(guest.avatarUrl!!).status)
    }

    @Test
    fun from211TheVisitorSeesEverySpeakerButControlsNone() = devTest {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(newer.value.address, DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD))
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM && it.hasQueue }
        assertEquals(14, queueItems(DevWorld.LIVING_ROOM).size)
        assertTrue(HomeRows(client).read().isNotEmpty())
        listOf<suspend () -> Unit>({ speaker.playPause() }, { speaker.next() }, { speaker.changeVolume(DevWorld.LIVING_ROOM, 5) })
            .forEach { command -> assertEquals(22, errorCodeOf(command)) }
    }

    @Test
    fun switchingUsersShowsTheOtherUsersSpeakers() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM }
        session.leave()
        assertEquals(SignInResult.Success, session.signIn(baseUrl, DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD))
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.BEDROOM }
        val (demo, guest) = session.accounts.value
        assertEquals(SignInResult.Success, session.use(demo.id))
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM }
        session.remove(guest.id)
        assertEquals(listOf(DEV_USERNAME), session.accounts.value.map { it.username })
        assertIs<SessionState.Ready>(session.state.value)
    }

    @Test
    fun unknownCommandIsRejectedWith12() = devTest {
        signIn()
        assertEquals(12, errorCodeOf { client.call("players/cmd/teleport") })
    }

    @Test
    fun itemsArePagedWithLimitAndOffset() = devTest {
        signIn()
        val all = queueItems(DevWorld.LIVING_ROOM)
        val page = decodeList<QueueItem>(
            client.call(
                "player_queues/items",
                buildJsonObject {
                    put("queue_id", DevWorld.LIVING_ROOM)
                    put("limit", 5)
                    put("offset", 10)
                },
            ),
        )
        assertEquals(all.drop(10).take(4), page)
    }

    private fun told(events: List<JsonObject>) = events.filter { it.getValue("event").jsonPrimitive.content.startsWith("queue_") }.map { event ->
        when (val data = event.getValue("data")) {
            is JsonObject -> maJson.decodeFromJsonElement(PlayerQueue.serializer(), data).run { "${currentItem!!.title} ${elapsedTime.toInt()}" + if (extras.starting) " starting" else "" }
            else -> "at ${data.jsonPrimitive.double.toInt()}"
        }
    }

    /* player_queues/controller.py `next`: the item is named at once at its start, and only a second later it is started. */
    @Test
    fun nextNamesTheTrackAtItsStartAndStartsItASecondLater() {
        var now = 1_000.0
        val events = mutableListOf<JsonObject>()
        val world = DevWorld(now = { now }, emit = { synchronized(events) { events += it } })
        world.queueNext(DevWorld.LIVING_ROOM)
        assertEquals(listOf("Distant Thimble 0"), told(events))
        events.clear()
        now += 0.6
        world.queueNext(DevWorld.LIVING_ROOM)
        now += 0.6
        world.tick()
        assertEquals(listOf("Distant Garden (Reprise) 0"), told(events), "another press puts the start off")
        events.clear()
        now += 0.5
        world.tick()
        assertEquals(listOf("Distant Garden (Reprise) 0 starting", "Distant Garden (Reprise) 0", "at 0"), told(events))
    }

    /* `handle_play_action` holds `play_action_in_progress` until the speaker plays; the position is the speaker's from then on. */
    @Test
    fun aSpeakerThatFillsItsBufferIsToldOfAsStarting() {
        var now = 1_000.0
        val events = mutableListOf<JsonObject>()
        val world = DevWorld(bufferSeconds = 4.0, now = { now }, emit = { synchronized(events) { events += it } })
        world.queueSeek(DevWorld.LIVING_ROOM, 20)
        now += 3.9
        world.tick()
        assertEquals(listOf("Slow Ferry 20 starting"), told(events))
        events.clear()
        now += 1.2
        world.tick()
        assertEquals(listOf("Slow Ferry 21", "at 21"), told(events))
    }

    /* `on_player_position_jumped` tells the time at once, `on_player_update` the item half a second later. */
    @Test
    fun atTheEndOfATrackTheNextOnesTimeComesBeforeItsName() {
        var now = 1_000.0
        val events = mutableListOf<JsonObject>()
        val world = DevWorld(now = { now }, emit = { synchronized(events) { events += it } })
        val start = queueOf(world, DevWorld.LIVING_ROOM)
        now += start.currentItem!!.duration!! - start.elapsedTime + 0.1
        world.tick(naming = 0.5)
        assertEquals(listOf("at 0"), told(events))
        assertEquals(start.currentIndex, queueOf(world, DevWorld.LIVING_ROOM).currentIndex)
        now += 0.5
        world.tick(naming = 0.5)
        assertEquals("Distant Thimble 0", told(events)[1])
        assertTrue(queueOf(world, DevWorld.LIVING_ROOM).elapsedTime > 0, "a speaker never reports exactly the start")
        assertEquals(0.6, queueOf(world, DevWorld.LIVING_ROOM).positionAt(now), 0.001)
    }

    @Test
    fun playingQueueAdvancesWhenTheTrackEnds() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        val start = queueOf(world, DevWorld.LIVING_ROOM)
        val remaining = start.currentItem!!.duration!! - start.elapsedTime
        now += remaining + 1
        world.tick()
        val advanced = queueOf(world, DevWorld.LIVING_ROOM)
        assertEquals(start.currentIndex!! + 1, advanced.currentIndex)
        assertEquals(PlaybackState.PLAYING, advanced.state)
        assertEquals(now, advanced.elapsedTimeLastUpdated, 0.001)
        assertEquals(1.0, advanced.positionAt(now), 0.001)
        val bedroom = queueOf(world, DevWorld.BEDROOM)
        now += 120
        world.tick()
        assertEquals(bedroom, queueOf(world, DevWorld.BEDROOM))
    }

    @Test
    fun queueItemsCarryProcessingChains() = devTest {
        signIn()
        val living = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.currentItem != null }.getValue(DevWorld.LIVING_ROOM)
        val chain = living.currentItem!!.streamDetails!!.audioProcessing!!
        assertEquals(listOf(DevWorld.LIVING_ROOM), chain.outputs.single().playerIds)
        assertEquals(true, chain.outputs.single().fidelity.bitPerfect)
        val items = queueItems(DevWorld.LIVING_ROOM)
        assertEquals(listOf(living.currentIndex!!), items.indices.filter { items[it].streamDetails?.audioProcessing != null })
        assertEquals(living.currentItem!!.streamDetails, items[living.currentIndex!!].streamDetails)
    }

    @Test
    fun theFirstTenTracksShowEveryBranchOfThePath() {
        val library = DevLibrary()
        val names = ProviderNames(mapOf(FILES to "Dev Files", SPOTIFY to "Spotify"), emptyMap())
        fun stream(trackId: Int): StreamDetails = maJson.decodeFromJsonElement(
            QueueItem.serializer(),
            itemJson("q", Item("i", library.tracks.single { it.itemId == "$trackId" }), 0, listOf("p")),
        ).streamDetails!!
        fun path(trackId: Int, local: LocalStage? = null) = audioPathOf(stream(trackId), "p", "p", local, names)!!
        fun check(trackId: Int, verdict: PathVerdict?, vararg reasons: NotBitPerfectReason) {
            assertEquals(verdict, path(trackId).verdict)
            assertEquals(reasons.toList(), path(trackId).reasons)
        }

        check(1, null)
        check(2, PathVerdict.POOR, NotBitPerfectReason.LossySource(128, PathVerdict.POOR))
        check(3, PathVerdict.BIT_PERFECT)
        assertEquals("Spotify", (path(3).stages.first() as PathStage.Source).provider?.name)
        check(4, PathVerdict.BIT_PERFECT)
        check(5, PathVerdict.GOOD, NotBitPerfectReason.Resampled(96_000, 48_000))
        check(6, PathVerdict.GOOD, NotBitPerfectReason.Dsp, NotBitPerfectReason.Normalisation)
        check(7, PathVerdict.EXCELLENT, NotBitPerfectReason.Crossfade)
        assertEquals(AudioQuality.HI_RES, path(8).sourceQuality)
        check(8, PathVerdict.BIT_PERFECT)
        assertEquals("s16le", stream(9).audioProcessing!!.outputs.single().outputFormat!!.contentType)
        val output = OutputFormat(48_000, 16, fromDevice = true)
        val onThisDevice = path(9, LocalStage(null, output, 100, false)).stages.filterIsInstance<PathStage.Output>().single()
        assertTrue(onThisDevice.matchedByServer)
        check(10, PathVerdict.FAIR, NotBitPerfectReason.LossySource(320, PathVerdict.FAIR))
        assertEquals(null, stream(11).audioProcessing)
        val radio = maJson.decodeFromJsonElement(QueueItem.serializer(), itemJson("q", Item("r", library.radios.first()), 0, listOf("p")))
        assertEquals(PathVerdict.POOR, audioPathOf(radio.streamDetails, "p", "p", null, names)!!.verdict)
    }

    @Test
    fun aTrackTellsItsSizeAndLoudnessAndTheWebPlayerIsSentOpus() {
        val library = DevLibrary()
        fun path(trackId: Int, playerId: String) = maJson.decodeFromJsonElement(
            QueueItem.serializer(),
            itemJson("q", Item("i", library.tracks.single { it.itemId == "$trackId" }), 0, listOf(playerId)),
        ).let { audioPathOf(it.streamDetails, playerId, playerId, null, ProviderNames.NONE)!! }
        val source = path(6, "p").stages.first() as PathStage.Source
        assertEquals(-10.8, source.loudness!!, 0.001)
        assertTrue(source.size!! > 0 && source.duration!! > 0 && source.albumLoudness!! < 0)
        assertEquals(PathOutcome.BIT_PERFECT, path(4, "p").outcome)
        assertEquals(PathOutcome.LOSSY_DELIVERY, path(4, DevWorld.SHOWN_WEB_PLAYER).outcome)
        assertEquals(PathOutcome.LOSSY_SOURCE, path(2, DevWorld.SHOWN_WEB_PLAYER).outcome)
    }

    private fun reasonsAt(playing: PlayingStream?) =
        playing?.let { audioPathOf(it.details, it.speakerId, it.leaderId, null, ProviderNames.NONE)?.reasons }

    private suspend fun fixAll(vararg settings: ServerSetting) {
        val fixes = PathFixes(client, session, players, queues, scope)
        val playing = speaker.playingNow.value?.stream!!
        val scopes = fixes.scopes.awaitFirst { it != null }
        val offered = pathFixesOf(reasonsAt(playing)!!, playing, players.players.value, scopes, matchingHelps = false)
        assertEquals(settings.toSet(), offered.values.map { (it as PathFix.Server).setting }.toSet())
        offered.values.forEach { fixes.apply(it as PathFix.Server) }
    }

    @Test
    fun everyFixTakesItsChangeOutOfThePath() = devTest {
        signIn()
        speaker.speakers.awaitFirst { it.isNotEmpty() }
        speaker.select(DevWorld.BEDROOM)
        speaker.playingNow.map { it?.stream }.awaitFirst { it?.speakerId == DevWorld.BEDROOM }
        assertEquals(
            listOf(NotBitPerfectReason.Dsp, NotBitPerfectReason.PlaybackSpeed(1.25), NotBitPerfectReason.Overlay, NotBitPerfectReason.Normalisation),
            reasonsAt(speaker.playingNow.value?.stream),
        )
        fixAll(ServerSetting.DSP, ServerSetting.SPEED, ServerSetting.AMBIENT_SOUND, ServerSetting.NORMALISATION)
        speaker.playingNow.map { it?.stream }.awaitFirst { reasonsAt(it) == emptyList<NotBitPerfectReason>() }
    }

    @Test
    fun crossfadeAndNormalizationGoOffAndOnAgain() = devTest {
        signIn()
        val settings = speakerSettings()
        val length = CrossfadeLength.Fixed(8, 1..15)
        assertEquals(SoundSettings(true, length), settings.sound(DevWorld.LIVING_ROOM))
        assertEquals(SoundSettings(false, length), settings.setNormalization(DevWorld.LIVING_ROOM, on = false))
        assertEquals(SoundSettings(true, length), settings.sound(DevWorld.BEDROOM))
        assertEquals(SoundSettings(true, length), settings.setNormalization(DevWorld.LIVING_ROOM, on = true))

        settings.crossfades.awaitFirst { it[DevWorld.LIVING_ROOM] == true }
        listOf(false, true).forEach { on ->
            settings.setCrossfade(DevWorld.LIVING_ROOM, on)
            settings.crossfades.awaitFirst { it[DevWorld.LIVING_ROOM] == on }
        }
        settings.setCrossfadeSeconds(9)
        assertEquals(length.copy(seconds = 9), settings.sound(DevWorld.BEDROOM)?.crossfade)
    }

    @Test
    fun aBookPlaysAtAnotherSpeed() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf("library://audiobook/1"), PlayOption.REPLACE)
        speaker.nowPlaying.awaitFirst { it?.hasSpeed == true && it.speed == 1.0 }
        speaker.setSpeed(1.5)
        speaker.nowPlaying.awaitFirst { it?.speed == 1.5 }
        assertEquals(3, errorCodeOf { speaker.setSpeed(3.5) })
    }

    @Test
    fun crossfadeGoesWithTheNextTrack() = devTest {
        signIn()
        val crossfade = listOf(NotBitPerfectReason.Crossfade)
        speaker.playingNow.map { it?.stream }.awaitFirst { it != null }
        speaker.play(queueItems(DevWorld.LIVING_ROOM)[6].queueItemId)
        speaker.playingNow.map { it?.stream }.awaitFirst { reasonsAt(it) == crossfade }
        fixAll(ServerSetting.CROSSFADE)
        assertEquals(crossfade, reasonsAt(speaker.playingNow.value?.stream))
        speaker.nowPlaying.awaitFirst { it?.isHeard == true }
        speaker.play(queueItems(DevWorld.LIVING_ROOM)[6].queueItemId)
        speaker.playingNow.map { it?.stream }.awaitFirst { reasonsAt(it) == emptyList<NotBitPerfectReason>() }
    }

    @Test
    fun onlyAnAdminChangesThePlayerSettings() = devTest {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(baseUrl, DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD))
        players.players.awaitFirst { it.isNotEmpty() }
        assertEquals(22, errorCodeOf { queues.setNormalisation(DevWorld.BEDROOM, on = false) })
        assertEquals(22, errorCodeOf { players.turnOffDsp(DevWorld.BEDROOM) })
        val settings = speakerSettings()
        assertEquals(ChannelSetting(OutputChannels.STEREO), settings.outputChannels(DevWorld.BEDROOM))
        assertEquals(22, errorCodeOf { settings.rename(DevWorld.BEDROOM, "Den") })
        settings.offered.awaitFirst { !it }
        queues.setCrossfade(DevWorld.BEDROOM, on = false)
        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD)
        queues.setCrossfade(DevWorld.BEDROOM, on = false)
        assertEquals(22, errorCodeOf { queues.setNormalisation(DevWorld.BEDROOM, on = false) })
    }

    @Test
    fun everyTrackButTheSpotifyLikeOneStreamsWhatItLists() {
        val library = DevLibrary()
        val names = ProviderNames(mapOf(FILES to "Dev Files", SPOTIFY to "Spotify", SOUNDCLOUD to "SoundCloud"), emptyMap())
        library.tracks.take(40).filter { pathCaseOf(it) != PathCase.LISTED_LOSSY_PLAYS_LOSSLESS }.forEach { track ->
            val item = maJson.decodeFromJsonElement(MediaItem.serializer(), fullJson(track))
            val listed = listedQualityOf(item, names)!!
            val stream = maJson.decodeFromJsonElement(QueueItem.serializer(), itemJson("q", Item("i", track), 0)).streamDetails
            val playing = qualityLineOf(stream, "p", "p", null, names)!!
            assertEquals(listed.format to listed.source, playing.format to playing.source, "track ${track.itemId}")
        }
    }

    @Test
    fun libraryTracksListMappingsOfDifferentQualities() = devTest {
        signIn()
        val providers = ProvidersRepository(client, session, scope)
        val names = providers.names.awaitFirst { it.nameOf(FILES) != null }
        assertEquals("Spotify", names.nameOf(SPOTIFY))
        assertEquals("Dev Files", names.nameOf("filesystem_local"))
        suspend fun listed(trackId: Int) = listedQualityOf(library.item(MediaType.TRACK, "$trackId", "library"), names)!!

        val twoMappings = library.item(MediaType.TRACK, "8", "library")
        assertEquals(2, twoMappings.providerMappings.size)
        assertEquals(QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 96_000), names.sourceOf(FILES)), listed(8))
        assertEquals(QualityLine(null, FormatParts("VORBIS", false, bitRate = 320), names.sourceOf(SPOTIFY)), listed(3))
        assertEquals(QualityLine(null, FormatParts("MP3", false, bitRate = 128), names.sourceOf(SOUNDCLOUD)), listed(2))
        assertTrue(listed(4).tier != null)
        assertEquals("Dev Files", listed(4).source?.name)
    }

    @Test
    fun twoAlbumsListNoFormatAndOnlyOneHasItOnItsTracks() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it.nameOf(FILES) != null }
        val albums = library.library(LibraryKind.ALBUMS, 0, 100).items
        assertEquals(setOf("Sleepless Orchard", "Paper Thimbles"), albums.filter { listedQualityOf(it, names) == null }.map { it.name }.toSet())
        suspend fun quality(name: String) = albums.single { it.name == name }.let { albumQualityOf(it, library.albumTracks(it.itemId, it.provider), names) }
        assertEquals(QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 96_000), names.sourceOf(FILES)), quality("Sleepless Orchard"))
        assertNull(quality("Paper Thimbles"))
    }

    @Test
    fun anAlbumAtTwoSourcesListsOnlySpotifysFormatAndPlaysBetterFromFiles() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it.nameOf(FILES) != null }
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items.single { it.name == "Live at the Slow Compass" }
        assertEquals(QualityLine(QualityTier.LOSSLESS, FormatParts("FLAC", true, 16, 44_100), names.sourceOf(SPOTIFY)), listedQualityOf(album, names))
        assertEquals(
            QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 96_000), names.sourceOf(FILES)),
            albumQualityOf(album, library.albumTracks(album.itemId, album.provider), names),
        )
    }

    private fun qualitiesWith(names: StateFlow<ProviderNames>): ItemQualities {
        val playing = PlayingAudio(speaker.playingNow, flowOf(false), flowOf(null), names, players.players, scope)
        return ItemQualities(library, session, names, playing.now, speaker.queueList.mapNotNull { it?.items }, scope)
    }

    private suspend fun assertOneQuality(names: ProviderNames, expected: QualityLine, forms: List<MediaItem>) =
        listOf(forms, forms.reversed()).forEach { order ->
            val qualities = qualitiesWith(MutableStateFlow(names))
            order.forEach { assertEquals(expected, qualities.predict(it)) }
            order.forEach { assertEquals(expected, qualities.now(it)) }
        }

    /* On real threads, where flows of their own for the title and the quality arrive one after the other. */
    @Test
    fun theTitleAndTheQualityOfWhatPlaysChangeTogether() = devTest {
        signIn()
        val audio = PlayingAudio(speaker.playingNow, flowOf(false), flowOf(null), ProvidersRepository(client, session, scope).names, players.players, scope)
        val seen = MutableStateFlow(emptySet<Pair<String, Int?>>())
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf("library://track/5", "library://track/6"), PlayOption.REPLACE)
        audio.track.awaitFirst { it?.track?.title == "Distant Thimble" }
        val watching = scope.launch(Dispatchers.Unconfined) { audio.track.collect { now -> now?.let { seen.value += it.track.title to it.quality?.format?.sampleRate } } }
        repeat(20) { i ->
            if (i % 2 == 0) speaker.next() else speaker.previous()
            delay(30)
        }
        watching.cancel()
        assertEquals(setOf<Pair<String, Int?>>("Distant Thimble" to 48_000, "Distant Garden (Reprise)" to 44_100), seen.value)
    }

    /* From the middle of a long track to a short one and back, read as a screen reads them: at any time, not only as they change. */
    @Test
    fun noTrackIsShownAtThePositionOrTheLyricLineOfAnother() = devTest {
        signIn()
        val long = "Harbour Song"
        val audio = PlayingAudio(speaker.playingNow, flowOf(false), flowOf(null), ProvidersRepository(client, session, scope).names, players.players, scope)
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf("library://track/24", "library://track/8"), PlayOption.REPLACE)
        audio.track.awaitFirst { it?.track?.title == long }
        val lines = List(218) { LyricLine(it * 1_000L, "$it") }
        val wrong = MutableStateFlow(emptyList<String>())
        var read = 0
        val reading = scope.launch(Dispatchers.Default) {
            while (true) {
                val shown = audio.track.value ?: continue
                val at = speaker.position(shown.now)
                val line = currentLineIndex(lines, (at * 1_000).toLong())
                val from = if (shown.track.title == long && shown.now.progress?.elapsed == 101.0) 101 else 0
                if (at.toInt() !in from..from + 5 || line !in from..from + 5) wrong.value += "${shown.track.title} at $at"
                read++
                yield()
            }
        }
        repeat(8) {
            speaker.seek(101)
            audio.track.awaitFirst { it?.now?.progress?.elapsed == 101.0 }
            speaker.next()
            audio.track.awaitFirst { it?.track?.title != long }
            delay(20)
            speaker.previous()
            audio.track.awaitFirst { it?.track?.title == long }
        }
        reading.cancel()
        assertTrue(read > 100)
        assertEquals(emptyList(), wrong.value)
    }

    @Test
    fun theMixedAlbumHasOneQualityHoweverItIsOpened() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it.nameOf(FILES) != null }
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items.single { it.name == "Hollow Gardens" }
        val ofTracks = library.albumTracks(album.itemId, album.provider).mapNotNull { listedQualityOf(it, names) }
        assertTrue(ofTracks.any { it.tier == QualityTier.HI_RES } && ofTracks.any { !it.format.lossless && it.source?.name == "SoundCloud" })
        val hiRes = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 96_000), names.sourceOf(FILES))
        assertOneQuality(names, hiRes, listOf(album.copy(providerMappings = emptyList()), album))
    }

    @Test
    fun spotifysCopyOfALibraryAlbumHasTheQualityOfTheLibrarysOwn() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it.nameOf(FILES) != null }
        val (copy, album) = library.artistAlbums("sp-artist-2", SPOTIFY).firstNotNullOf { copy ->
            library.libraryItemOf(copy)?.takeIf { listedQualityOf(it, names) != listedQualityOf(copy, names) }?.let { copy to it }
        }
        assertOneQuality(names, listedQualityOf(album, names)!!, listOf(copy.copy(providerMappings = emptyList()), copy, album))
    }

    @Test
    fun aTrackListedFromFilesThatStreamsFromSpotifyShowsSpotifyOnceItPlays() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names
        names.awaitFirst { it.nameOf(FILES) != null }
        val qualities = qualitiesWith(names)
        val playlist = library.library(LibraryKind.PLAYLISTS, 0, 10).items.single { it.name == "Songs Spotify Also Has" }
        val row = library.playlistTracks(playlist.itemId, playlist.provider).single { it.itemId == STREAMED_FROM_SPOTIFY }
        val libraryRow = library.item(MediaType.TRACK, row.itemId, row.provider)
        assertEquals("Dev Files", qualities.predict(row)?.source?.name)
        assertEquals("Dev Files", qualities.now(libraryRow)?.source?.name)

        val streamed = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 44_100), names.value.sourceOf(SPOTIFY))
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf(playlist.uri), PlayOption.REPLACE, startItem = row.uri)
        listOf(row, libraryRow).forEach { shown -> assertEquals(streamed, qualities.of(shown).first { it == streamed }) }
        speaker.next()
        speaker.nowPlaying.awaitFirst { it != null && it.title != row.name }
        listOf(row, libraryRow).forEach { assertEquals(streamed, qualities.now(it)) }
    }

    @Test
    fun aPlaylistListsSpotifysTracksAndTheirLibraryItemsPlayBetterFromFiles() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it.nameOf(FILES) != null }
        val playlist = library.library(LibraryKind.PLAYLISTS, 0, 10).items.single { it.name == "Songs Spotify Also Has" }
        val tracks = library.playlistTracks(playlist.itemId, playlist.provider)
        val listed = tracks.first()
        assertEquals(SPOTIFY, listed.provider)
        assertEquals(QualityLine(QualityTier.LOSSLESS, FormatParts("FLAC", true, 16, 44_100), names.sourceOf(SPOTIFY)), listedQualityOf(listed, names))
        val qualities = qualitiesWith(MutableStateFlow(names))
        val hiRes = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", true, 24, 96_000), names.sourceOf(FILES))
        assertEquals(hiRes, qualities.predict(listed))
        assertEquals(hiRes, listedQualityOf(library.item(MediaType.TRACK, listed.itemId, listed.provider), names))
        assertNull(library.libraryItemOf(tracks.last()))
        assertEquals(listedQualityOf(tracks.last(), names), qualities.predict(tracks.last()))

        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf(playlist.uri), PlayOption.REPLACE, startItem = listed.uri)
        speaker.nowPlaying.awaitFirst { it?.title == listed.name }
        speaker.playingNow.map { it?.stream }.awaitFirst { stream -> stream?.details?.let { it.provider == FILES && it.audioFormat?.sampleRate == 96_000 } == true }
    }

    @Test
    fun providersServeAShapeToTintColoursOnlyOrNoIcon() = devTest {
        signIn()
        val providers = ProvidersRepository(client, session, scope)
        val names = providers.names.awaitFirst { it.nameOf(FILES) != null }

        val files = assertNotNull(names.sourceOf(FILES)?.icon)
        assertEquals(ProviderIconRef(DEV_SERVER_ID, "filesystem_local", ProviderIconVariant.MONOCHROME), files)
        val shape = assertNotNull(providers.icon(files))
        assertEquals("image/svg+xml", shape.mimeType)
        assertTrue(shape.bytes.decodeToString().startsWith("<svg"))

        val spotify = assertNotNull(names.sourceOf(SPOTIFY)?.icon)
        assertEquals(ProviderIconRef(DEV_SERVER_ID, "spotify", ProviderIconVariant.DEFAULT), spotify)
        val coloured = assertNotNull(providers.icon(spotify))
        assertEquals("image/png", coloured.mimeType)
        assertNotNull(ImageIO.read(ByteArrayInputStream(coloured.bytes)))

        assertEquals(ProviderIconVariant.DARK, names.sourceOf(SOUNDCLOUD)?.icon?.variant)
        assertEquals("RadioBrowser", names.sourceOf(RADIO)?.name)
        assertNull(names.sourceOf(RADIO)?.icon)
        assertNull(providers.icon(ProviderIconRef(DEV_SERVER_ID, "radiobrowser", ProviderIconVariant.DEFAULT)))
        assertNull(providers.icon(ProviderIconRef(DEV_SERVER_ID, "spotify", ProviderIconVariant.MONOCHROME)))
    }

    @Test
    fun bigQueueIsOnKitchen() {
        val world = DevWorld(bigQueue = true)
        assertEquals(1_200, queueOf(world, DevWorld.KITCHEN).itemCount)
        assertEquals(0, queueOf(DevWorld(), DevWorld.KITCHEN).itemCount)
    }

    private suspend fun episodesOf(podcast: String, limit: Int? = null) = client.call(
        "music/podcasts/podcast_episodes",
        buildJsonObject {
            put("item_id", podcast)
            put("provider_instance_id_or_domain", "library")
            limit?.let { put("limit", it) }
        },
    )!!.jsonArray.map { it.jsonObject }

    private fun JsonObject.of(key: String) = (this[key] as? JsonPrimitive)?.content

    @Test
    fun episodesAreInThreeStatesAndComeAsTheServiceListsThem() = devTest {
        signIn()
        val listed = episodesOf("1", limit = 2)
        assertEquals((1..6).map { "$it" }, listed.map { it.of("position") })
        assertEquals(listOf("true", "true", "false", "null", "false", "null"), listed.map { it.of("fully_played") })
        assertEquals("754000", listed[2].of("resume_position_ms"))
        assertEquals("filesystem_local--dev://podcast_episode/1-3", listed[2].of("uri"))
        assertEquals(emptyList(), episodesOf("3"))
        assertEquals(2, errorCodeOf { episodesOf("99") })
    }

    @Test
    fun aNewerServerSortsAndCutsTheEpisodes() = devTest {
        signIn(on = newer.value)
        assertEquals(listOf("6", "5"), episodesOf("1", limit = 2).map { it.of("position") })
    }

    @Test
    fun theLibraryOffersItsAudiobooksAndPodcasts() = devTest {
        signIn()
        assertEquals(LibraryKind.entries, library.offeredKinds())
        library.albumTracks("3", "library")
        val podcasts = library.library(LibraryKind.PODCASTS, 0, 10).items.onEach { library.checkEmpty(it) }
        val empty = library.emptyItems.first()
        assertEquals(listOf("3"), podcasts.filter { empty.contentsOf(it) == Contents.NONE }.map { it.itemId })
        assertEquals((6 downTo 1).map { "1-$it" }, library.podcastEpisodes("1", "library").map { it.itemId })
        val book = library.item(MediaType.AUDIOBOOK, "1", "library")
        assertEquals("Petra Saltmarsh" to listOf("Osric Thimblewood"), book.byline to book.narrators)
        assertEquals("Bram Oddfellow", library.item(MediaType.AUDIOBOOK, "2", "library").byline)
        val found = library.search("kettle")
        assertEquals(listOf("2") to listOf("1"), found.audiobooks.map { it.itemId } to found.podcasts.map { it.itemId })
    }

    @Test
    fun aPodcastThatIsNotInTheLibraryIsFoundOpenedPlayedAndAdded() = devTest {
        withSession(DevServer(0, noSpoken = true)) { client, session ->
            val library = LibraryRepository(client)
            suspend fun listed() = library.library(LibraryKind.PODCASTS, 0, 10).items.map { it.name }
            assertEquals(emptyList(), listed())
            assertEquals(LibraryKind.entries, library.offeredKinds())
            val found = library.search("kettle hour").podcasts.single()
            assertEquals("filesystem_local--dev://podcast/1", found.uri)
            assertEquals(found.name, library.item(found.mediaType, found.itemId, found.provider).name)
            assertEquals(6, library.podcastEpisodes(found.itemId, found.provider).size)
            QueuesRepository(client, session, clock, scope).playMedia(DevWorld.KITCHEN, listOf(found.uri), PlayOption.REPLACE, startItem = null)
            val kitchen = decodeList<PlayerQueue>(client.call("player_queues/all")).single { it.queueId == DevWorld.KITCHEN }
            assertEquals("Limescale, a Love Story", kitchen.currentItem?.name)
            client.call("music/library/add_item", buildJsonObject { put("item", found.uri) })
            assertEquals(listOf(found.name), listed())
        }
    }

    @Test
    fun aBookStepsThroughItsChaptersAndSkipsHalfAMinute() = devTest {
        signIn()
        selectSpeaker(DevWorld.KITCHEN)
        speaker.playMedia(listOf("library://audiobook/1"), PlayOption.REPLACE, startItem = "2")
        assertEquals("Petra Saltmarsh", speaker.nowPlaying.awaitFirst { it?.chapter?.name == "A Visitor by the Low Road" }?.artist)
        speaker.next()
        val third = speaker.nowPlaying.awaitFirst { it?.chapter?.name == "Seventeen Steps" }
        speaker.skip(third.skipSeconds)
        assertEquals(5_731, kitchen().elapsedTime.toInt())
        speaker.previous()
        speaker.previous()
        speaker.nowPlaying.awaitFirst { it?.chapter?.name == "A Visitor by the Low Road" }
    }

    private suspend fun plays(uri: String, startItem: String? = null): PlayerQueue {
        queues.playMedia(DevWorld.KITCHEN, listOf(uri), PlayOption.REPLACE, startItem)
        return kitchen()
    }

    private suspend fun kitchen() = decodeList<PlayerQueue>(client.call("player_queues/all")).single { it.queueId == DevWorld.KITCHEN }

    private suspend fun book(id: String) = client.call(
        "music/audiobooks/get",
        buildJsonObject {
            put("item_id", id)
            put("provider_instance_id_or_domain", "library")
        },
    )!!.jsonObject

    @Test
    fun aBookGoesOnFromWhereItWasLeftOrFromAChapter() = devTest {
        signIn()
        assertEquals(7_383.0, plays("library://audiobook/1").elapsedTime)
        skipped += 60
        queues.pause(DevWorld.KITCHEN)
        val book = book("1")
        assertEquals("${kitchen().elapsedTime.toInt() * 1_000}", book.of("resume_position_ms"))
        assertEquals(12, book.getValue("metadata").jsonObject.getValue("chapters").jsonArray.size)
        assertEquals(2_849.0, plays("library://audiobook/1", startItem = "2").elapsedTime)
        assertEquals(3, errorCodeOf { plays("library://audiobook/1", startItem = "13") })
        assertEquals(0.0, plays("library://audiobook/4").elapsedTime)
    }

    @Test
    fun aPodcastPlaysOnFromTheOldestThatIsNotPlayedOrTheChosenOne() = devTest {
        signIn()
        val oldest = plays("library://podcast/1")
        assertEquals(Triple("Limescale, a Love Story", 4, 753.0), Triple(oldest.currentItem?.name, oldest.itemCount, oldest.elapsedTime))
        val chosen = plays("library://podcast/1", startItem = "filesystem_local--dev://podcast_episode/1-6")
        assertEquals("Whistle Notes" to 1, chosen.currentItem?.name to chosen.itemCount)
        assertEquals(1, plays("filesystem_local--dev://podcast_episode/1-4").itemCount)
    }

    @Test
    fun homeRowsAndItems() = devTest {
        signIn()
        val rows = HomeRows(client).read()
        assertEquals(
            listOf(
                "Recently played",
                "Recently added albums",
                "Random artists",
                "Favorite playlists",
                "Favorite radio stations",
                "In progress",
                "Recently favorited tracks",
            ),
            rows.map { it.name },
        )
        assertTrue(rows.all { it.provider == "recommendations" })
        val items = rows.associate { it.name to library.rowItems(it).items }
        assertEquals(emptyList(), items.getValue("Recently favorited tracks"))
        val played = items.getValue("Recently played")
        assertEquals(
            setOf(MediaType.ALBUM, MediaType.ARTIST, MediaType.PLAYLIST, MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST),
            played.map { it.mediaType }.toSet(),
        )
        assertTrue(items.getValue("Recently added albums").all { it.mediaType == MediaType.ALBUM })
        assertTrue(items.getValue("Random artists").all { it.mediaType == MediaType.ARTIST })
        assertEquals(9, items.getValue("Favorite playlists").size)
        assertEquals(5, items.getValue("Favorite radio stations").size)
        val shown = items.values.flatten()
        assertEquals(setOf(MediaType.AUDIOBOOK, MediaType.PODCAST_EPISODE), items.getValue("In progress").map { it.mediaType }.toSet())
        val (fromLibrary, elsewhere) = shown.partition { it.provider == "library" }
        val (episodes, fromSpotify) = elsewhere.partition { it.mediaType == MediaType.PODCAST_EPISODE }
        assertEquals(listOf("1-3", "1-5"), episodes.map { it.itemId })
        assertTrue(fromLibrary.all { it.uri == "library://${it.mediaType.name.lowercase()}/${it.itemId}" })
        assertEquals(listOf("spotify--dev://artist/sp-artist-2"), fromSpotify.map { it.uri })
        assertTrue(shown.any { it.art == null }, "some row items show the placeholder")
        val proxyIds = shown.mapNotNull { it.art?.proxyId }
        assertEquals(HttpStatusCode.OK, http.get("$baseUrl/imageproxy/${proxyIds.first()}?size=256").status)
        assertEquals((shown - episodes.toSet()).filter { it.art != null }.distinctBy { it.uri }.size, proxyIds.distinct().size, "an episode has the cover of its podcast")
    }

    @Test
    fun aHomeChangedInTheAppIsTheUsersOnTheServer() = devTest {
        val newer = DevServer(0, serverVersion = "2.11.1")
        val guest = devUsers.first { it.username == DEV_GUEST_USERNAME }
        withServer(newer) { client ->
            val rows = HomeRows(client)
            rows.read()
            assertEquals(setOf("recommendations", SPOTIFY, MUSICBRAINZ), rows.choices.first().map { it.row.provider }.toSet())
            coroutineScope {
                val told = async(start = CoroutineStart.UNDISPATCHED) { LibraryRepository(client).userChanges.first() }
                assertTrue(rows.show("$MUSICBRAINZ://folder/artist_events", true))
                told.await()
            }
            assertTrue(rows.rename("$SPOTIFY://folder/genres_and_moods", "Moods"))
            assertTrue(rows.show("$SPOTIFY://folder/genres_and_moods", true))
            val shown = HomeRows(client).read()
            assertTrue("Moods" in shown.map { it.name })
            val library = LibraryRepository(client)
            val timeline = library.rowItems(shown.single { it.isTimeline }).items
            assertEquals(listOf(true, true, true, false), timeline.map { artistDayOf(it, LocalDate.now().monthValue, LocalDate.now().dayOfMonth) != null })
            assertEquals(setOf(MediaType.GENRE, MediaType.FOLDER), library.rowItems(shown.single { it.name == "Moods" }).items.map { it.mediaType }.toSet())
        }
        assertEquals(guest.preferences, newer.preferencesOf(guest), "another user's stay")
    }

    @Test
    fun theGuestsHomeFollowsItsDiscoverLayout() = devTest {
        session.use(DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD)
        assertEquals(
            listOf(
                "Favorite radio stations",
                "In progress",
                "Most played tracks",
                "Recently favorited tracks",
                "Recently played",
                "Recently added albums",
                "Favorite playlists",
            ),
            HomeRows(client).read().map { it.name },
        )
    }

    @Test
    fun wholeNumbersSentAsFloatsKeepEveryItemAndItsQuality() = devTest {
        signIn()
        val args = buildJsonObject {
            put("limit", 500)
            put("offset", 0)
        }
        val rawAlbums = client.call("music/albums/library_items", args)!!.jsonArray.map { it.jsonObject }
        val rawTracks = client.call("music/tracks/library_items", args)!!.jsonArray.map { it.jsonObject }
        fun isFloat(value: kotlinx.serialization.json.JsonElement?) = (value as? JsonPrimitive)?.content?.contains('.') == true
        assertTrue(rawAlbums.any { isFloat(it["year"]) })
        assertTrue(rawTracks.any { isFloat(it["disc_number"]) })
        val rates = rawTracks.flatMap { it.getValue("provider_mappings").jsonArray }.map { it.jsonObject.getValue("audio_format").jsonObject["sample_rate"] }
        assertTrue(rates.any(::isFloat))

        val albums = decodeList<MediaItem>(JsonArray(rawAlbums))
        val tracks = decodeList<MediaItem>(JsonArray(rawTracks))
        assertEquals(rawAlbums.size, albums.size)
        assertEquals(rawTracks.size, tracks.size)
        assertTrue(albums.filter { it.year != null }.size == rawAlbums.count { it["year"] !is JsonNull && it["year"] != null })
        assertTrue(tracks.all { it.discNumber >= 1 })
        val names = ProviderNames(mapOf(FILES to "Dev Files", SPOTIFY to "Spotify", SOUNDCLOUD to "SoundCloud"), emptyMap())
        val cd = tracks.first { item -> item.providerMappings.any { it.audioFormat?.sampleRate == 44_100 && it.audioFormat?.contentType == "flac" } }
        assertTrue(listedQualityOf(cd, names)?.tier != null)
    }

    @Test
    fun recentlyAddedAlbumsAreFullAlbumsLikeTheRealServer() = devTest {
        signIn()
        val row = HomeRows(client).read().first { it.itemId == "recently_added_albums" }
        val raw = client.call(
            "music/recommendations/items",
            buildJsonObject {
                put("provider", row.provider)
                put("item_id", row.itemId)
            },
        )!!.jsonArray.map { it.jsonObject }
        assertTrue(raw.all { "image" !in it && "provider_mappings" in it && "metadata" in it })
        assertTrue(raw.any { "images" in it.getValue("metadata").jsonObject })
        val albums = library.rowItems(row).items
        assertTrue(albums.all { it.artistNames.isNotEmpty() })
        assertTrue(albums.any { it.art != null })
        val played = client.call(
            "music/recommendations/items",
            buildJsonObject {
                put("provider", RECOMMENDATIONS)
                put("item_id", "recently_played")
            },
        )!!.jsonArray.map { it.jsonObject }
        assertTrue(played.all { "image" in it && "artists" !in it })
    }

    @Test
    fun aNewServerCutsItsRowsAndListsThemWhole() = devTest {
        signIn()
        val row = HomeRows(client).read().first { it.itemId == "recently_added_albums" }
        assertEquals(false, library.rowItems(row).hasMore, "the dev server says it is 2.10")
        withServer(DevServer(0, serverVersion = "2.11.1")) { client ->
            val newer = LibraryRepository(client)
            val shelf = newer.rowItems(row)
            assertTrue(shelf.hasMore)
            assertEquals(10, shelf.items.size)
            val whole = PagedList(24, MediaItem::uri) { offset, limit -> newer.fullRow(row, offset, limit) }
            while (!whole.state.value.endReached) whole.loadMore()
            assertEquals(60, whole.state.value.items.size)
            assertEquals(shelf.items, whole.state.value.items.take(10))
            assertTrue(newer.rowItems(row.copy(itemId = "favorite_radio")).let { !it.hasMore && it.items.isNotEmpty() })
        }
    }

    @Test
    fun theFoldersOfAProviderAreWalked() = devTest { walksFolders() }

    @Test
    fun from211TheFoldersOfAProviderAreWalked() = devTest { walksFolders(newer.value) }

    private suspend fun walksFolders(on: DevServer = server) {
        signIn(on)
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it != ProviderNames.NONE }
        val browser = FolderBrowser(pageSize = 96, readRoot = { library.browseRoot(names) }, pagesOf = library::folderPages)
        suspend fun page() = browser.place.first().page
        suspend fun open(name: String) {
            assertTrue(browser.open(page().items.single { it.name == name }))
            browser.loadMore()
        }
        browser.refresh()
        assertEquals(listOf("Dev Files", "Spotify", "RadioBrowser"), page().items.map { it.name })
        assertEquals(listOf("Dev Files", "Spotify", "RadioBrowser"), page().items.map { names.browsedSource(it)?.name })
        open("Dev Files")
        assertEquals("Untitled Tape.flac", page().items.last().name)
        open("Empty Crate")
        assertTrue(page().let { it.endReached && it.items.isEmpty() })
        browser.up()
        open("Loose Takes")
        assertFalse(page().endReached)
        repeat(2) { browser.loadMore() }
        assertEquals(240, page().items.size)
        assertTrue(page().endReached)
        browser.up()
        open("Hollin Vey")
        open("Attic Light")
        assertEquals(listOf("Dev Files", "Hollin Vey", "Attic Light"), browser.place.first().names)
        val track = page().items.first()
        assertEquals("filesystem_local--dev://track/Hollin Vey/Attic Light/${track.name}", track.uri)
        assertEquals("library", library.item(MediaType.TRACK, track.itemId, track.provider).provider)
        repeat(3) { browser.up() }
        open("Spotify")
        assertEquals(listOf(false, true), page().items.map { it.isPlayable })
        open("New Releases")
        assertTrue(page().items.all { it.mediaType == MediaType.ALBUM && it.provider == SPOTIFY })
    }

    @Test
    fun onlyFrom211AFolderComesInPages() = devTest {
        fun request(limit: Int, offset: Int) = buildJsonObject {
            put("path", "$FILES://Loose Takes")
            put("limit", limit)
            put("offset", offset)
        }
        signIn()
        assertEquals(241, client.call("music/browse", request(10, 5))!!.jsonArray.size)
        withServer(DevServer(0, serverVersion = "2.11.1")) { client ->
            assertEquals("..", client.call("music/browse", request(10, 0))!!.jsonArray.first().jsonObject.of("name"))
            assertEquals(6, client.call("music/browse", request(10, 235))!!.jsonArray.size)
        }
    }

    @Test
    fun aProviderThatHasNoFoldersOrIsGoneIsNotBrowsed() = devTest {
        signIn()
        suspend fun list(path: String) = client.call("music/browse", buildJsonObject { put("path", path) })!!.jsonArray.map { it.jsonObject.of("path") }
        assertEquals(999, errorCodeOf { list("$SOUNDCLOUD://") })
        assertEquals(999, errorCodeOf { list("$FILES://No Such Folder") })
        server.unloadProvider(FILES)
        assertEquals(listOf("root"), list("$FILES://Loose Takes"))
        assertEquals(listOf("$SPOTIFY://", "$RADIO://"), list("root"))
    }

    @Test
    fun aFolderPlaysWithAllBelowIt() = devTest {
        signIn()
        assertEquals("Attic Light", plays("$FILES://folder/Hollin Vey/Attic Light").currentItem?.mediaItem?.album?.name)
        assertTrue(plays("$FILES://folder/Hollin Vey").itemCount > 50)
        assertEquals(2, errorCodeOf { plays("$FILES://folder/Empty Crate") })
        assertEquals("library", plays("$FILES://track/Untitled Tape.flac").currentItem?.mediaItem?.provider)
    }

    @Test
    fun rowItemsNeedAProvider() = devTest {
        signIn()
        val withoutProvider = buildJsonObject { put("item_id", "recently_played") }
        assertEquals(3, errorCodeOf { client.call("music/recommendations/items", withoutProvider) })
    }

    @Test
    fun flakyServerFailsTheSecondRow() = devTest {
        withServer(DevServer(0, flaky = true)) { client ->
            val flakyLibrary = LibraryRepository(client)
            val rows = HomeRows(client).read()
            assertTrue(flakyLibrary.rowItems(rows[0]).items.isNotEmpty())
            assertEquals(1, errorCodeOf { flakyLibrary.rowItems(rows[1]) })
            assertTrue(flakyLibrary.rowItems(rows[2]).items.isNotEmpty())
        }
    }

    @Test
    fun anErrorInsideTheServerIsAnsweredAndTheConnectionStays() = devTest {
        val broken = DevServer(0, beforePlayback = { throw StackOverflowError() }).apply { start() }
        try {
            signedInSocket(broken) {
                suspend fun replyTo(messageId: String, command: String): JsonObject {
                    request(messageId, command) { put("queue_id", DevWorld.LIVING_ROOM) }
                    return receiveUntil(messageId).last()
                }
                assertEquals("999", replyTo("3", "player_queues/next").getValue("error_code").jsonPrimitive.content)
                assertTrue("result" in replyTo("4", "time"))
            }
        } finally {
            broken.stop()
        }
    }

    @Test
    fun slowServerDelaysMusicReplies() = devTest {
        val waits = Channel<Long>(Channel.UNLIMITED)
        val due = CompletableDeferred<Unit>()
        withServer(DevServer(0, musicDelayMillis = 300, wait = { waits.send(it); due.await() })) { client ->
            coroutineScope {
                val rows = async { HomeRows(client).read() }
                assertEquals(300, waits.receive())
                client.call("time")
                assertFalse(rows.isCompleted)
                due.complete(Unit)
                assertTrue(rows.await().isNotEmpty())
            }
        }
    }

    @Test
    fun libraryPagesThroughAllTracks() = devTest {
        signIn()
        val offsets = mutableListOf<Int>()
        val paged = PagedList(100) { offset, limit ->
            offsets += offset
            library.library(LibraryKind.TRACKS, offset, limit)
        }
        while (!paged.state.value.endReached) {
            paged.loadMore()
            assertFalse(paged.state.value.failed)
        }
        val tracks = paged.state.value.items
        assertTrue(tracks.size in 550..700, "about 630 tracks, got ${tracks.size}")
        assertEquals((0..tracks.size / 100).map { it * 100 }, offsets)
        assertEquals(tracks.size, tracks.map { it.itemId }.distinct().size)
        assertTrue(tracks.all { it.mediaType == MediaType.TRACK && it.album != null && it.artists.isNotEmpty() })
        assertTrue(tracks.all { it.duration in 25..40 || it.itemId in songLengths })
    }

    @Test
    fun everyLibraryOrderTheAppOffersSortsItsList() = devTest { assertLibraryOrders(server) }

    @Test
    fun everyLibraryOrderTheAppOffersSortsItsListOnANewerServer() = devTest { assertLibraryOrders(newer.value) }

    private suspend fun assertLibraryOrders(on: DevServer) {
        signIn(on)
        val info = (session.state.value as SessionState.Ready).server
        LibraryKind.entries.forEach { kind ->
            val offered = kind.sorts.optionsOn(info)
            val byName = library.library(kind, 0, 1_000).items
            kind.sorts.options.forEach { order ->
                val sorted = library.library(kind, 0, 1_000, order, seed = 1).items
                assertEquals(byName.toSet(), sorted.toSet(), "$kind $order")
                /* Without a seed, as 2.10 shuffles, a short list can come back in its order by name. */
                if (order in offered && order != kind.sorts.default) assertNotEquals(byName, sorted, "$kind $order")
            }
        }
        val years = library.library(LibraryKind.ALBUMS, 0, 100, SortOrder.NEWEST_FIRST).items.map { it.year ?: 0 }
        assertEquals(years.sortedDescending(), years)
        val artists = library.library(LibraryKind.TRACKS, 0, 1_000, SortOrder.ARTIST).items.map { it.artistNames.lowercase() }
        assertEquals(artists.sorted(), artists)
        val unsupported = buildJsonObject { put("order_by", "year_desc") }
        assertEquals(3, errorCodeOf { client.call("music/tracks/library_items", unsupported) })
    }

    @Test
    fun aRandomLibraryKeepsItsShuffleAcrossPages() = devTest {
        signIn(on = newer.value)
        suspend fun albums(offset: Int, limit: Int, seed: Int) = library.library(LibraryKind.ALBUMS, offset, limit, SortOrder.RANDOM, seed = seed).items
        val whole = albums(0, 100, seed = 7)
        assertEquals(whole, albums(0, 40, seed = 7) + albums(40, 60, seed = 7))
        assertNotEquals(whole, albums(0, 100, seed = 8))
    }

    @Test
    fun aBigLibraryOpensAtALetterAndReadsBothWays() = devTest {
        withServer(DevServer(0, bigLibrary = true, serverVersion = "2.11.1")) { other ->
            val big = LibraryRepository(other)
            listOf(SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A).forEach { order ->
                val letters = big.letterIndex(LibraryKind.ALBUMS, order)
                val whole = big.library(LibraryKind.ALBUMS, 0, 1_000, order).items
                assertEquals(27, letters.size)
                assertEquals(if (order == SortOrder.NAME_A_TO_Z) "#" else "Z", letters.first().letter)
                val start = letters.first { it.letter == "R" }.offset
                assertTrue(whole[start].sortName!!.startsWith("r") && !whole[start - 1].sortName!!.startsWith("r"))

                val paged = PagedList(96, MediaItem::uri, start) { offset, limit -> big.library(LibraryKind.ALBUMS, offset, limit, order) }
                while (!paged.state.value.endReached) paged.loadMore()
                while (paged.state.value.start > 0) paged.loadBefore()
                assertEquals(whole, paged.state.value.items)
            }
            assertEquals(emptyList(), big.letterIndex(LibraryKind.ALBUMS, SortOrder.ARTIST))
            assertEquals(emptyList(), big.letterIndex(LibraryKind.RADIO, SortOrder.NAME_A_TO_Z))
        }
    }

    @Test
    fun libraryHasEveryKind() = devTest {
        signIn()
        fun sortKey(name: String) =
            listOf("the ", "a ", "an ").fold(name.lowercase()) { key, article -> key.removePrefix(article) }
        val counts = LibraryKind.entries.associateWith { kind ->
            val all = library.library(kind, 0, 500).items
            assertEquals(all.map { sortKey(it.name) }.sorted(), all.map { sortKey(it.name) }, "$kind sorted by sort_name")
            all
        }
        assertEquals(24, counts.getValue(LibraryKind.ARTISTS).size)
        assertEquals(74, counts.getValue(LibraryKind.ALBUMS).size)
        assertEquals(9, counts.getValue(LibraryKind.PLAYLISTS).size)
        assertEquals(5, counts.getValue(LibraryKind.RADIO).size)
        assertEquals(1, counts.getValue(LibraryKind.ARTISTS).count { it.art == null })
        assertTrue(counts.getValue(LibraryKind.ALBUMS).count { it.art == null } in 2..4)
        assertEquals(listOf("Mixtape Without a Sleeve", "Unlabelled Field Recordings"), counts.getValue(LibraryKind.PLAYLISTS).filter { it.art == null }.map { it.name })
        assertTrue(counts.getValue(LibraryKind.ALBUMS).any { it.name.length > 50 })
        assertTrue(counts.getValue(LibraryKind.ARTISTS).any { it.name.length > 40 })
        assertTrue(counts.getValue(LibraryKind.ALBUMS).mapNotNull { it.year }.distinct().size > 20)
        val second = library.library(LibraryKind.ALBUMS, 10, 5).items
        assertEquals(counts.getValue(LibraryKind.ALBUMS).drop(10).take(5), second)
        listOf("tracks", "albums").forEach { kind ->
            val raw = client.call("music/$kind/library_items", buildJsonObject { put("limit", 20) })!!.jsonArray
            assertTrue(
                raw.all { item ->
                    val mappings = item.jsonObject.getValue("provider_mappings").jsonArray.map { it.jsonObject }
                    mappings.isNotEmpty() &&
                        mappings.all { "audio_format" in it && "provider_domain" in it && "in_library" in it }
                },
                "$kind list items carry a provider mapping with an audio format",
            )
            val artists = raw.flatMap { it.jsonObject.getValue("artists").jsonArray }.map { it.jsonObject }
            assertTrue(artists.none { "image" in it || "year" in it }, "$kind list items name artists without image or year")
        }
    }

    @Test
    fun trackOnlyArtistIsLeftOutOfAlbumArtists() = devTest {
        signIn()
        val guest = "Tamsin Gale-Ferrow"
        assertTrue(library.library(LibraryKind.ARTISTS, 0, 500).items.none { it.name == guest })
        val everyone = decodeList<MediaItem>(
            client.call(
                "music/artists/library_items",
                buildJsonObject {
                    put("limit", 500)
                    put("album_artists_only", false)
                },
            ),
        )
        assertEquals(25, everyone.size)
        val found = library.search("tamsin").artists.single()
        assertEquals(guest, found.name)
        assertEquals(emptyList(), library.artistAlbums(found.itemId, "library"))
        val tracks = library.artistTracks(found.itemId, "library")
        assertTrue(tracks.size in 2..3)
        assertTrue(tracks.all { track -> track.album?.itemId != null && track.artists.single().name == guest })
    }

    @Test
    fun searchFindsAcrossTypes() = devTest {
        signIn()
        val results = library.search("QUILL")
        listOf(results.artists, results.albums, results.tracks, results.playlists, results.radio).forEach { group ->
            assertTrue(group.isNotEmpty())
            assertTrue(group.all { it.name.contains("quill", ignoreCase = true) })
        }
        val limited = library.search("a", limit = 2)
        listOf(limited.artists, limited.albums, limited.tracks, limited.playlists, limited.radio).forEach { group ->
            assertEquals(2, group.size)
        }
        assertTrue(library.search("   ").isEmpty)
        assertTrue(library.search("zzzz-nothing").isEmpty)
    }

    @Test
    fun aSearchCanBeNarrowedToASource() = devTest {
        signIn()
        val sources = ProvidersRepository(client, session, scope).names.awaitFirst { it != ProviderNames.NONE }.searchSources()
        assertEquals(listOf("filesystem_local--dev", "library", "radiobrowser", "soundcloud", "spotify"), sources.map { it.key }.sorted())
        suspend fun albums(query: String, key: String?) = library.search(query, sources.firstOrNull { it.key == key }).albums.map { it.name to it.provider }
        val own = "Paper Harbour" to "library"
        val streamed = "Quiet Harbour" to "spotify--dev"
        assertTrue(albums("harbour", null).containsAll(listOf(own, streamed)))
        assertTrue(own in albums("harbour", "library") && streamed !in albums("harbour", "library"))
        assertEquals(listOf(streamed), albums("harbour", "spotify"))
        assertEquals(listOf("Attic Light" to "library"), albums("attic", "spotify"))
        assertEquals(listOf("Harbour Lights, Rough Mix" to "soundcloud--dev"), albums("harbour", "soundcloud"))
    }

    @Test
    fun oneAlbumHasTwoDiscs() = devTest {
        signIn()
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items.single { it.name == "Twelve Hundred Small Studies" }
        val tracks = library.albumTracks(album.itemId, album.provider)
        val discs = tracks.groupBy { it.discNumber }
        assertEquals(listOf(1, 2), discs.keys.toList())
        discs.values.forEach { disc -> assertEquals((1..disc.size).toList(), disc.map { it.trackNumber }) }
        val others = library.library(LibraryKind.ALBUMS, 0, 100).items.filter { it.itemId != album.itemId }
        assertTrue(library.albumTracks(others.first().itemId, "library").all { it.discNumber == 1 })
    }

    @Test
    fun albumPageData() = devTest {
        signIn()
        val summary = library.library(LibraryKind.ALBUMS, 0, 100).items.first { it.art != null }
        val album = library.item(MediaType.ALBUM, summary.itemId, summary.provider)
        assertEquals(summary.name, album.name)
        assertEquals(summary.art, album.art)
        assertTrue(album.year != null && album.artistNames.isNotEmpty())
        val tracks = library.albumTracks(album.itemId, album.provider)
        assertTrue(tracks.size in 4..12)
        assertEquals((1..tracks.size).toList(), tracks.map { it.trackNumber })
        assertTrue(tracks.all { it.album?.itemId == album.itemId })
        val track = library.item(MediaType.TRACK, tracks[1].itemId, "library")
        assertEquals(tracks[1].name, track.name)
        val artist = album.artists.first()
        assertTrue(library.artistAlbums(artist.itemId, "library").any { it.itemId == album.itemId })
        val artistTracks = library.artistTracks(artist.itemId, "library")
        assertTrue(artistTracks.isNotEmpty())
        assertTrue(artistTracks.all { track -> track.artists.any { it.itemId == artist.itemId } })
        assertEquals(2, errorCodeOf { library.item(MediaType.ALBUM, "99999", "library") })
        val playlist = library.library(LibraryKind.PLAYLISTS, 0, 10).items.first()
        assertEquals(playlist.name, library.item(MediaType.PLAYLIST, playlist.itemId, "library").name)
        val radio = library.library(LibraryKind.RADIO, 0, 10).items.first()
        assertEquals(radio.name, library.item(MediaType.RADIO, radio.itemId, "library").name)
    }

    @Test
    fun oneArtistHasReleasesOfEveryKindAndSomeOnlyOnSpotify() = devTest {
        signIn()
        val summary = library.library(LibraryKind.ARTISTS, 0, 100).items.single { it.name == "Hollin Vey" }
        val artist = library.item(MediaType.ARTIST, summary.itemId, summary.provider)
        val releases = library.artistReleases(artist.itemId, artist.provider, { artist }).all
        assertEquals(releases.size, releases.map { Triple(it.name, it.albumType, it.version) }.distinct().size)
        val sections = releaseSections(ArtistReleases(releases)).associate { it.kind to it.items }
        assertEquals(setOf(ReleaseKind.ALBUM, ReleaseKind.EP, ReleaseKind.SINGLE), sections.keys)
        val spotifyOnly = releases.filter { it.provider == "spotify--dev" }.map { it.name }
        assertEquals(setOf("Lantern Weather", "Quiet Harbour", "Folded Maps", "Weather for Two"), spotifyOnly.toSet())
        assertTrue(sections.getValue(ReleaseKind.ALBUM).size >= 10)
        assertTrue(sections.getValue(ReleaseKind.SINGLE).any { it.name == "Weather for Two" })
        assertEquals("library", releases.single { it.name == "Weather for Two" && it.albumType == "album" && it.version.isEmpty() }.provider)
        assertEquals("Compass Without a Needle", sections.getValue(ReleaseKind.ALBUM).last().name)
        val notOwned = releases.single { it.name == "Lantern Weather" }
        assertEquals(notOwned.name, library.item(MediaType.ALBUM, notOwned.itemId, notOwned.provider).name)
        assertTrue(library.albumTracks(notOwned.itemId, notOwned.provider).all { it.provider == "spotify--dev" && it.uri.startsWith("spotify--dev://track/") })

        val popular = library.artistTopTracks(artist.itemId, artist.provider).tracks
        assertEquals(POPULAR_TRACK_LIMIT, popular.size)
        assertEquals("spotify--dev", popular[2].provider)
        assertTrue(popular.all { track -> track.artists.any { it.name == "Hollin Vey" } })
        val other = library.library(LibraryKind.ARTISTS, 0, 100).items.first { it.name != "Hollin Vey" }
        assertEquals(ArtistTracksKind.ARTIST, library.artistTopTracks(other.itemId, other.provider).kind)
    }

    @Test
    fun everySortOfAnArtistsReleasesOrdersAllOfThemOnEitherServer() = devTest {
        listOf("2.10.16", "2.11.2").map { DevServer(0, tidal = true, serverVersion = it) }.forEach { other ->
            withServer(other) { client ->
                val library = LibraryRepository(client)
                val releases = library.artistReleases("2", "library", { library.item(MediaType.ARTIST, "2", "library") })
                releaseSections(releases).forEachIndexed { at, usual ->
                    assertEquals(usual.kind.sorts.options, usual.sort.options, "${usual.kind}")
                    val sorted = usual.sort.options.associateWith { order -> releaseSections(releases) { order }[at].items }
                    sorted.forEach { (order, items) -> assertEquals(usual.items.toSet(), items.toSet(), "${usual.kind} $order") }
                    assertEquals(sorted.size, sorted.values.distinct().size, "${usual.kind}")
                    val popularities = sorted.getValue(SortOrder.MOST_POPULAR).map { releases.popularityOf(it) ?: -1 }
                    assertEquals(popularities.sortedDescending(), popularities)
                }
            }
        }
    }

    @Test
    fun anArtistOnTwoServicesCanBeNarrowedToEither() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it != ProviderNames.NONE }
        val releases = library.artistReleases("2", "library", { library.item(MediaType.ARTIST, "2", "library") }, names::listsArtistAlbums)
        val sources = releases.sources(names)
        assertEquals(listOf("library", "soundcloud", "spotify"), sources.map { it.key })
        val (own, soundcloud, spotify) = sources.map(releases::from)
        assertTrue(own.all { it.provider == "library" })
        assertEquals(listOf("Kitchen Demos", "Harbour Lights, Rough Mix", "Borrowed Staircase"), soundcloud.map { it.name })
        assertTrue(spotify.all { it.provider == "spotify--dev" } && spotify.any { it.name == "Attic Light" })
        assertEquals("soundcloud--dev", library.albumTracks(soundcloud.first().itemId, "soundcloud--dev").first().provider)
    }

    @Test
    fun anAlbumHasItsVersionsAndMoreFromItsArtistOrNeither() = devTest {
        signIn()
        val albums = library.library(LibraryKind.ALBUMS, 0, 100).items
        suspend fun rowsOf(name: String) = albums.single { it.name == name }.let { library.albumRows(library.item(MediaType.ALBUM, it.itemId, it.provider)) }

        val rows = rowsOf("Weather for Two")
        assertEquals(setOf("" to 2021, "Deluxe Edition" to 2022, "Live in Ostrel" to 2023), rows.versions.map { it.version to it.year }.toSet())
        assertEquals("Lantern Weather", rows.moreFromArtist.first().name)
        assertFalse(rows.moreFromArtist.any { it.name == "Weather for Two" })
        assertEquals(listOf("soundcloud--dev"), rowsOf("Borrowed Staircase").versions.map { it.provider })

        val deluxe = rows.versions.single { it.version == "Deluxe Edition" }
        val fromDeluxe = library.albumRows(library.item(MediaType.ALBUM, deluxe.itemId, deluxe.provider))
        assertEquals(1, fromDeluxe.versions.count { it.provider == "library" })

        val alone = library.item(MediaType.ALBUM, "23", "library")
        assertEquals(AlbumRows(), library.albumRows(alone))
    }

    @Test
    fun aTrackHasAllOfItsRowsOrNone() = devTest {
        signIn()
        val title = library.albumTracks("61", "library").first()
        val rows = library.trackRows(library.item(MediaType.TRACK, title.itemId, title.provider))
        assertEquals("513" to "Weather for Two", title.itemId to title.name)
        assertEquals(12, rows.similar.size)
        assertEquals(
            listOf("Weather for Two", "Deluxe Edition · Weather for Two", "Live in Ostrel · Weather for Two"),
            rows.versions.map(::trackVersionLine),
        )
        assertEquals(listOf("Deluxe Edition", "Live in Ostrel"), rows.albums.map { it.version })

        val deluxe = rows.versions.single { it.version == "Deluxe Edition" }
        val fromDeluxe = library.trackRows(library.item(MediaType.TRACK, deluxe.itemId, deluxe.provider))
        assertEquals(listOf("", "Live in Ostrel"), fromDeluxe.versions.map { it.version })
        assertEquals(listOf("library", "spotify--dev"), fromDeluxe.albums.map { it.provider })

        assertEquals(TrackRows(), library.trackRows(library.item(MediaType.TRACK, "1", "library")))
    }

    @Test
    fun theLibraryCanBeNarrowedToWhatAServiceGaveIt() = devTest {
        signIn()
        val names = ProvidersRepository(client, session, scope).names.awaitFirst { it != ProviderNames.NONE }
        val sources = library.librarySources(LibraryKind.ALBUMS, names)
        assertEquals(listOf("filesystem_local--dev", "spotify"), sources.map { it.key })
        assertEquals(setOf("Weather for Two", "Attic Light", "Borrowed Staircase", "Live at the Slow Compass"), library.library(LibraryKind.ALBUMS, 0, 100, source = sources.last()).items.map { it.name }.toSet())
        assertEquals(emptyList(), library.librarySources(LibraryKind.RADIO, names))
    }

    @Test
    fun theArtistOpenedFromItsSpotifyItemIsTheLibrarysWithItsLibraryOnlyAlbums() = devTest {
        signIn()
        val artist = library.item(MediaType.ARTIST, "sp-artist-2", "spotify--dev")
        assertEquals("library", artist.provider)
        val releases = library.artistReleases("sp-artist-2", "spotify--dev", { artist }).all
        assertTrue(releases.any { it.name == "Tram Lines" && it.provider == "library" })
        assertTrue(releases.any { it.name == "Lantern Weather" })
        assertEquals(releases.size, releases.map { Triple(it.name, it.albumType, it.version) }.distinct().size)
        val other = library.library(LibraryKind.ARTISTS, 0, 100).items.first { it.name != "Hollin Vey" }
        val own = library.artistTopTracks(other.itemId, other.provider)
        assertEquals(ArtistTracksKind.ARTIST, own.kind)
        assertTrue(own.tracks.isNotEmpty())
    }

    @Test
    fun aTopTrackKnownOnlyToMusicBrainzPlaysButItsAlbumDoesNotOpen() = devTest {
        signIn(on = newer.value)
        val track = library.artistTopTracks("3", "library").tracks.single { it.provider == "external" }
        assertEquals("Rooms Above the Ferry Office", track.album?.name)
        assertNull(track.albumPage)
        assertEquals("3", track.artistPage?.itemId)
        assertTrue(track.providerMappings.isEmpty())
        selectSpeaker(DevWorld.KITCHEN)
        assertTrue(speaker.playMedia(listOf(track.uri), PlayOption.PLAY))
        assertNull(speaker.nowPlaying.awaitFirst { it?.title == track.name }?.albumPage)
    }

    @Test
    fun anAlbumOnlyOnSpotifyPlays() = devTest {
        signIn()
        val album = library.artistAlbums("sp-artist-2", "spotify--dev").single { it.name == "Lantern Weather" }
        selectSpeaker(DevWorld.KITCHEN)
        assertTrue(speaker.playMedia(listOf(album.uri), PlayOption.REPLACE))
        val tracks = library.albumTracks(album.itemId, album.provider)
        speaker.nowPlaying.awaitFirst { it?.title == tracks.first().name }
        assertEquals(tracks.map { it.uri }, queueItems(DevWorld.KITCHEN).map { it.mediaItem?.uri })
    }

    @Test
    fun aSleevelessPlaylistsFirstTrackHasArtAndABarePlaylistHasNone() = devTest {
        signIn()
        val playlists = library.library(LibraryKind.PLAYLISTS, 0, 10).items.associateBy { it.name }
        val sleeveless = playlists.getValue("Mixtape Without a Sleeve")
        assertTrue(library.firstPlaylistTracks(sleeveless.itemId, sleeveless.provider).first().art != null)
        val bare = playlists.getValue("Unlabelled Field Recordings")
        assertTrue(library.playlistTracks(bare.itemId, bare.provider).let { tracks -> tracks.isNotEmpty() && tracks.all { it.art == null } })
    }

    @Test
    fun bigPlaylistArrivesWhole() = devTest {
        signIn()
        val big = library.library(LibraryKind.PLAYLISTS, 0, 10).items.single { it.name == "The Very Long Drive North" }
        val tracks = library.playlistTracks(big.itemId, big.provider)
        assertEquals(1_300, tracks.size)
        assertTrue(tracks.all { it.mediaType == MediaType.TRACK })
        assertEquals(listOf(500, 500, 300), playlistTrackFrames(big.itemId, limit = 0))
        assertEquals(listOf(500, 500, 300), playlistTrackFrames(big.itemId, limit = null))
        assertEquals(500, library.firstPlaylistTracks(big.itemId, big.provider).size)
    }

    @Test
    fun aNewerServerCutsAPlaylistUnlessAskedForAllOfIt() = devTest {
        val newer = DevServer(0, serverVersion = "2.11.2")
        withServer(newer) { other ->
            val library = LibraryRepository(other)
            val big = library.library(LibraryKind.PLAYLISTS, 0, 10).items.single { it.name == "The Very Long Drive North" }
            assertEquals(1_300, library.playlistTracks(big.itemId, big.provider).size)
            assertEquals(listOf(1_300), playlistTrackFrames(big.itemId, limit = 0, on = newer))
            assertEquals(listOf(500), playlistTrackFrames(big.itemId, limit = null, on = newer))
            assertEquals(500, library.firstPlaylistTracks(big.itemId, big.provider).size)
        }
    }

    @Test
    fun aServicesOlderReleasesAreReadWhereTheServerHasThem() = devTest {
        suspend fun releases(version: String): List<MediaItem> {
            lateinit var releases: List<MediaItem>
            withServer(DevServer(0, bigLibrary = true, serverVersion = version)) { other ->
                releases = LibraryRepository(other).artistAlbums("sp-artist-2", "spotify--dev")
            }
            return releases
        }
        assertEquals(459, releases("2.11.2").size)
        assertEquals(100, releases("2.10.16").size)
    }

    @Test
    fun playAlbumReplacesQueueAndPlays() = devTest {
        signIn()
        selectSpeaker(DevWorld.KITCHEN)
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items[3]
        val tracks = library.albumTracks(album.itemId, album.provider)
        assertTrue(speaker.playMedia(listOf(album.uri), PlayOption.REPLACE))
        val queue = queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.state == PlaybackState.PLAYING }.getValue(DevWorld.KITCHEN)
        assertEquals(tracks.size, queue.itemCount)
        assertEquals(0, queue.currentIndex)
        assertEquals(tracks.map { it.itemId }, queueItems(DevWorld.KITCHEN).map { it.mediaItem?.itemId })
        val playing = speaker.nowPlaying.awaitFirst { it?.title == tracks.first().name }!!
        assertTrue(playing.isPlaying)

        val playlist = library.library(LibraryKind.PLAYLISTS, 0, 10).items.first()
        val artist = album.artists.first()
        speaker.playMedia(listOf(playlist.uri, artist.uri), PlayOption.REPLACE)
        val expected = library.playlistTracks(playlist.itemId, "library") + library.artistTracks(artist.itemId, "library")
        queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.itemCount == expected.size }
        assertEquals(expected.map { it.itemId }, queueItems(DevWorld.KITCHEN).map { it.mediaItem?.itemId })
    }

    @Test
    fun aShuffledAlbumPlaysAllItsTracksInAnotherOrderUntilItIsPlayedPlain() = devTest {
        signIn()
        selectSpeaker(DevWorld.KITCHEN)
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items[3]
        val tracks = library.albumTracks(album.itemId, album.provider).map { it.itemId }
        speaker.playMedia(listOf(album.uri), PlayOption.REPLACE, shuffled = true)
        queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.run { shuffleEnabled && state == PlaybackState.PLAYING } == true }
        val shuffled = queueItems(DevWorld.KITCHEN).map { it.mediaItem?.itemId }
        assertEquals(tracks.toSet(), shuffled.toSet())
        assertNotEquals(tracks, shuffled)

        speaker.playMedia(listOf(album.uri), PlayOption.REPLACE)
        queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.shuffleEnabled == false }
        assertEquals(tracks, queueItems(DevWorld.KITCHEN).map { it.mediaItem?.itemId })
    }

    @Test
    fun theSleepTimerStopsTheMusicInTimeOrAtTheEndOfTheTrack() = devTest {
        signIn(on = newer.value)
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
        speaker.setSleepTimer(SleepTimer.Minutes(50))
        speaker.sleepTimer.awaitFirst { it == SleepTimer.Minutes(50) }
        speaker.canStopAtEnd.awaitFirst { it }
        speaker.setSleepTimer(SleepTimer.EndOfTrack)
        speaker.sleepTimer.awaitFirst { it == SleepTimer.EndOfTrack }
        speaker.setSleepTimer(SleepTimer.Off)
        speaker.sleepTimer.awaitFirst { it == SleepTimer.Off }

        val title = speaker.nowPlaying.value!!.title
        client.call("players/sleep_timer/set", buildJsonObject { put("player_id", DevWorld.LIVING_ROOM); put("seconds", 5) })
        skipped += 6
        speaker.nowPlaying.awaitFirst { it?.isPlaying == false }
        speaker.sleepTimer.awaitFirst { it == SleepTimer.Off }

        queues.playPause(DevWorld.LIVING_ROOM)
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
        players.setSleepTimer(DevWorld.LIVING_ROOM, SleepTimer.EndOfTrack)
        skipped += speaker.nowPlaying.value!!.duration!!
        val stopped = speaker.nowPlaying.awaitFirst { it?.isPlaying == false }!!
        assertEquals(title, stopped.title)
    }

    @Test
    fun anEndlessMixPlaysAndOrdersItselfUntilSomethingElsePlays() = devTest {
        signIn()
        selectSpeaker(DevWorld.KITCHEN)
        val artist = library.library(LibraryKind.ARTISTS, 0, 100).items.first()
        val track = library.library(LibraryKind.TRACKS, 0, 100).items.first()
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items[3]
        listOf(artist, track, album).forEach { seed ->
            speaker.playMedia(listOf(endlessMixOf(seed.uri)), PlayOption.REPLACE)
            speaker.nowPlaying.awaitFirst { it?.isPlaying == true && it.ordersItself }
            assertTrue(queueItems(DevWorld.KITCHEN).size > 20)
            val from = speaker.nowPlaying.awaitFirst { it?.playingFrom?.name == seed.name }!!.playingFrom!!
            assertTrue(from.endless)
            assertEquals(seed.uri.takeIf { seed !== track }, from.page?.uri)
        }
        assertEquals(12, errorCodeOf { queues.setShuffle(DevWorld.KITCHEN, false) })
        assertEquals(12, errorCodeOf { queues.setRepeat(DevWorld.KITCHEN, RepeatMode.ALL) })
        speaker.playMedia(listOf(album.uri), PlayOption.REPLACE)
        val plain = speaker.nowPlaying.awaitFirst { it?.ordersItself == false }!!
        assertFalse(plain.shuffle)
        assertEquals(PlayingFrom(album.name, endless = false, page = plain.playingFrom?.page, namedByTrack = true), plain.playingFrom)
        assertEquals(album.uri, plain.playingFrom?.page?.uri)
    }

    @Test
    fun playTrackFromAnAlbumLeavesOutTheTracksBeforeIt() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        val album = library.library(LibraryKind.ALBUMS, 0, 100).items[5]
        val tracks = library.albumTracks(album.itemId, album.provider)
        suspend fun playsFrom(index: Int, startItem: String) {
            speaker.playMedia(listOf(album.uri), PlayOption.REPLACE, startItem = startItem)
            speaker.nowPlaying.awaitFirst { it?.title == tracks[index].name && it.isPlaying }
            val queue = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == tracks.size - index }.getValue(DevWorld.LIVING_ROOM)
            assertEquals(0, queue.currentIndex)
            assertEquals(tracks.drop(index).map { it.uri }, queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.uri })
        }
        playsFrom(2, tracks[2].itemId)
        playsFrom(3, tracks[3].uri)
        assertEquals(2, errorCodeOf { queues.playMedia(DevWorld.LIVING_ROOM, listOf(album.uri), PlayOption.REPLACE, startItem = "library://track/0") })
    }

    @Test
    fun aShuffledPlaylistStartsAtTheChosenTrackAndKeepsTheRest() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        queues.setShuffle(DevWorld.LIVING_ROOM, true)
        val playlist = library.library(LibraryKind.PLAYLISTS, 0, 10).items.single { it.name == "Songs Spotify Also Has" }
        val tracks = library.playlistTracks(playlist.itemId, playlist.provider)
        speaker.playMedia(listOf(playlist.uri), PlayOption.REPLACE, startItem = tracks[2].uri)
        val queue = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == tracks.size }.getValue(DevWorld.LIVING_ROOM)
        assertEquals(0, queue.currentIndex)
        val names = queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.name }
        assertEquals(tracks[2].name, names.first())
        assertEquals(tracks.map { it.name }.toSet(), names.toSet())
    }

    @Test
    fun playTrackFromAnArtistsListGoesOnWithTheRestOfIt() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        val popular = library.artistTopTracks("2", "library").tracks.map { it.uri }
        assertTrue(speaker.playFrom(popular, popular[2]))
        val queue = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == popular.size - 2 }.getValue(DevWorld.LIVING_ROOM)
        assertEquals(0, queue.currentIndex)
        assertEquals(popular.drop(2), queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.uri })
        assertNull(speaker.nowPlaying.awaitFirst { it?.isPlaying == true && it.playingFrom == null }?.playingFrom)

        queues.setShuffle(DevWorld.LIVING_ROOM, true)
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.shuffleEnabled == true }
        assertTrue(speaker.playFrom(popular, popular[3]))
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == popular.size }
        val shuffled = queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.uri }
        assertEquals(popular[3], shuffled.first())
        assertEquals(popular.toSet(), shuffled.toSet())
    }

    @Test
    fun playNextAndAddToQueue() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        val before = queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM] != null }.getValue(DevWorld.LIVING_ROOM)
        val current = before.currentIndex!!
        val title = speaker.nowPlaying.awaitFirst { it?.isPlaying == true }!!.title
        val tracks = library.library(LibraryKind.TRACKS, 200, 3).items

        speaker.playMedia(listOf(tracks[0].uri), PlayOption.NEXT)
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == 15 }
        assertEquals(tracks[0].itemId, queueItems(DevWorld.LIVING_ROOM)[current + 1].mediaItem?.itemId)
        assertEquals(current, queues.queues.value.getValue(DevWorld.LIVING_ROOM).currentIndex)
        assertEquals(title, speaker.nowPlaying.value?.title)

        val album = library.library(LibraryKind.ALBUMS, 0, 100).items[7]
        val albumTracks = library.albumTracks(album.itemId, album.provider)
        speaker.playMedia(listOf(album.uri), PlayOption.ADD)
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == 15 + albumTracks.size }
        val appended = queueItems(DevWorld.LIVING_ROOM).takeLast(albumTracks.size)
        assertEquals(albumTracks.map { it.itemId }, appended.map { it.mediaItem?.itemId })
        assertEquals(current, queues.queues.value.getValue(DevWorld.LIVING_ROOM).currentIndex)

        speaker.playMedia(listOf(tracks[1].uri), PlayOption.PLAY)
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.currentIndex == current + 1 }
        assertEquals(tracks[1].itemId, queueItems(DevWorld.LIVING_ROOM)[current + 1].mediaItem?.itemId)
        assertEquals(tracks[0].itemId, queueItems(DevWorld.LIVING_ROOM)[current + 2].mediaItem?.itemId)
        speaker.nowPlaying.awaitFirst { it?.title == tracks[1].name && it.isPlaying }
    }

    @Test
    fun autoplayMarksWhatItAddedAndTakesItOutAgain() = devTest {
        signIn(on = newer.value)
        selectSpeaker(DevWorld.BEDROOM)
        speaker.watchQueue(true)
        suspend fun shown(size: Int) = speaker.queueList.awaitFirst { it?.items?.size == size && it.total == size }!!.autoplay
        assertEquals(Autoplay(enabled = true, at = 4), shown(6))
        assertEquals(4, speaker.queueList.value?.autoplayedFrom)
        speaker.toggleAutoplay()
        assertEquals(Autoplay(enabled = false, at = 4), shown(4))
        assertNull(speaker.queueList.value?.autoplayedFrom)
        speaker.toggleAutoplay()
        assertEquals(4, shown(9)?.at)
        speaker.cycleRepeat()
        speaker.queueList.awaitFirst { it?.autoplay == null }
    }

    @Test
    fun someArtistsHaveSimilarOnesAndAppearOnOthersAlbums() = devTest {
        signIn()
        assertEquals(12, library.similarArtists("2", "library").size)
        assertEquals(emptyList(), library.similarArtists("3", "library"))
        assertEquals(emptyList(), library.appearsOn("25", "library"), "the dev server says it is 2.10")
        withServer(DevServer(0, serverVersion = "2.11.1")) { other ->
            val albums = LibraryRepository(other).appearsOn("25", "library")
            assertTrue(albums.isNotEmpty() && albums.all { it.artistNames != "Tamsin Gale-Ferrow" && it.artistNames.isNotEmpty() })
        }
    }

    @Test
    fun likesFollowTheServerAndFilterTheLibrary() = devTest {
        signIn()
        val likes = Likes(client, session, scope)
        val liked = library.library(LibraryKind.ALBUMS, 0, 100, likedOnly = true).items
        assertEquals(setOf("3", "12"), liked.map { it.itemId }.toSet())
        assertTrue(liked.all { it.favorite == true })

        val album = library.library(LibraryKind.ALBUMS, 0, 100).items.first { it.favorite != true }
        assertEquals(LikeOutcome.Done, likes.toggle(album))
        assertTrue(likes.known.value.isLiked(album))
        assertTrue(library.item(MediaType.ALBUM, album.itemId, "library").favorite == true)
        assertEquals(3, library.library(LibraryKind.ALBUMS, 0, 100, likedOnly = true).rawSize)
        likes.toggle(album)
        assertEquals(2, library.library(LibraryKind.ALBUMS, 0, 100, likedOnly = true).rawSize)

        val onlyOnSpotify = library.artistReleases("2", "library", { library.item(MediaType.ARTIST, "2", "library") }).all.first { it.provider != "library" }
        assertEquals(LikeOutcome.AddedToLibrary, likes.toggle(onlyOnSpotify))
        likes.toggle(onlyOnSpotify)
        assertEquals(LikeOutcome.Done, likes.toggle(onlyOnSpotify), "it stayed in the library")

        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD)
        assertEquals(22, errorCodeOf { likes.toggle(album) })
    }

    @Test
    fun whatIsMarkedPlayedStaysSoAndIsTold() = devTest {
        signIn()
        val log = ListenedLog(client, session, scope)
        val episode = library.podcastEpisodes("1", "library").first { it.listened == Listened.New }
        val told = scope.async(start = CoroutineStart.UNDISPATCHED) { client.events.first { it.event == "playlog_updated" } }
        log.mark(episode, PlayedMark.PLAYED)
        assertEquals(episode.uri, told.await().objectId)
        suspend fun reread() = library.podcastEpisodes("1", "library").single { it.uri == episode.uri }.listened
        assertEquals(Listened.Played, reread())
        log.mark(episode, PlayedMark.UNPLAYED)
        assertEquals(Listened.New, reread())
        val book = library.item(MediaType.AUDIOBOOK, "1", "library")
        log.mark(book, PlayedMark.PLAYED)
        assertEquals(Listened.Played, library.item(MediaType.AUDIOBOOK, "1", "library").listened)
    }

    @Test
    fun aPlaylistIsMadeWhereAProviderCan() = devTest {
        signIn()
        val providers = ProvidersRepository(client, session, scope).names.first { it != ProviderNames.NONE }
        val track = library.library(LibraryKind.TRACKS, 0, 1).items.single()
        val makers = providers.playlistMakersFor(track)
        assertEquals(listOf("Music Assistant", "Spotify"), makers.map { it.name })
        makers.forEach { maker ->
            val made = assertNotNull(library.createPlaylist("Rain on ${maker.name}", maker))
            library.addToPlaylist(made, track)
            assertEquals(listOf(track.uri), library.playlistTracks(made.itemId, "library").map { it.uri })
            assertEquals(maker.instanceId, made.providerMappings.single().providerInstance)
            assertTrue(library.editablePlaylists().any { it.uri == made.uri })
        }
        assertNull(library.createPlaylist("80s/90s", makers.first()), "2.10 takes no slash")
        withServer(DevServer(0, serverVersion = "2.11.1")) { other -> assertEquals("80s/90s", LibraryRepository(other).createPlaylist("80s/90s", makers.first())?.name) }
        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD)
        assertEquals(22, errorCodeOf { library.createPlaylist("Mine", makers.first()) })
    }

    @Test
    fun theLibraryTakesInAndLetsGo() = devTest {
        signIn()
        val members = LibraryMembers(client, session, scope)
        suspend fun albums() = library.library(LibraryKind.ALBUMS, 0, 500).items
        val album = library.item(MediaType.ALBUM, "3", "library")
        val tracks = library.library(LibraryKind.TRACKS, 0, 1_000).items.size
        members.remove(album)
        assertTrue(albums().none { it.uri == album.uri })
        assertTrue(library.library(LibraryKind.TRACKS, 0, 1_000).items.run { size < tracks && none { it.album?.uri == album.uri } })
        members.refresh(album)
        assertEquals(false, members.known.value.isInLibrary(album))
        members.add(album)
        assertTrue(albums().any { it.uri == album.uri })

        val onlyOnSpotify = library.artistReleases("2", "library", { library.item(MediaType.ARTIST, "2", "library") }).all.first { it.provider != "library" }
        assertEquals(false, members.known.value.isInLibrary(onlyOnSpotify))
        members.add(onlyOnSpotify)
        val stored = albums().single { it.name == onlyOnSpotify.name && it.year == onlyOnSpotify.year }
        assertEquals("library" to true, stored.provider to KnownMembers().isInLibrary(stored))
        members.remove(onlyOnSpotify)
        assertTrue(albums().none { it.uri == stored.uri })
        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD)
        assertEquals(22, errorCodeOf { members.add(onlyOnSpotify) })
    }

    private suspend fun otherApp(block: suspend (LibraryMembers) -> Unit) {
        val other = MaClient(KtorSocketFactory(http), scope)
        val otherSession = MaSession(other, SettingsSessionStore(MapSettings()), "casaamp-dev-other", scope)
        otherSession.start()
        assertEquals(SignInResult.Success, otherSession.signIn("http://127.0.0.1:${server.boundPort}", DEV_USERNAME, DEV_PASSWORD))
        block(LibraryMembers(other, otherSession, scope))
        other.disconnect()
    }

    /* A list of the library as a screen holds one. */
    private suspend fun followed(kind: LibraryKind): PagedList<MediaItem> {
        val list = PagedList(100, MediaItem::uri) { offset, limit -> library.library(kind, offset, limit) }
        val changes = LibraryMembers(client, session, scope).changes
        list.loadMore()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            followLibrary(changes, session.state.newConnections(), follow = { change ->
                list.change { it.after(change) }
                if (kind in change.outdated) Outdated.YES else Outdated.NO
            }, readAgain = { list.refresh() })
        }
        return list
    }

    @Test
    fun aListFollowsWhatAnotherAppDoesToTheLibrary() = devTest {
        signIn()
        listOf(
            LibraryKind.PODCASTS, LibraryKind.AUDIOBOOKS, LibraryKind.RADIO, LibraryKind.PLAYLISTS, LibraryKind.ALBUMS, LibraryKind.ARTISTS, LibraryKind.TRACKS,
        ).forEach { kind ->
            val list = followed(kind)
            val gone = list.state.value.items.first()
            otherApp { it.remove(gone) }
            assertTrue(list.state.awaitFirst { page -> page.items.none { it.uri == gone.uri } }.items.isNotEmpty(), "$kind")
        }
    }

    @Test
    fun aListTakesInWhatAnotherAppAdds() = devTest {
        signIn()
        val new = library.artistReleases("2", "library", { library.item(MediaType.ARTIST, "2", "library") }).all.first { it.provider != "library" }
        val list = followed(LibraryKind.ALBUMS)
        val before = list.state.value.items.size
        otherApp { it.add(new) }
        assertEquals(before + 1, list.state.awaitFirst { page -> page.items.any { it.name == new.name && it.year == new.year } }.items.size)
    }

    @Test
    fun aListFollowsASyncAndWhatHappenedWithoutAConnection() = devTest {
        signIn()
        val list = followed(LibraryKind.PODCASTS)
        val (first, second) = list.state.value.items
        server.syncWithout("podcast", first.itemId)
        list.state.awaitFirst { page -> first.uri !in page.items.map { it.uri } }
        list.change { it.filter { item -> item.uri == second.uri } }
        server.update("podcast", second.itemId) { JsonObject(it + ("name" to JsonPrimitive("Renamed"))) }
        list.state.awaitFirst { page -> page.items.any { it.name == "Renamed" } }
        server.dropConnections()
        list.state.awaitFirst { page -> page.items.any { it.uri == second.uri && it.name == second.name } }
    }

    @Test
    fun theLikedOnesFollowALikeFromAnotherAppOnEveryVersion() = devTest {
        listOf("2.10.16", "2.11.2").forEach { version ->
            val on = DevServer(0, serverVersion = version)
            withSession(on) { app, appSession ->
                val repository = LibraryRepository(app)
                val list = PagedList(100, MediaItem::uri) { offset, limit -> repository.library(LibraryKind.ALBUMS, offset, limit, likedOnly = true) }
                val changes = LibraryMembers(app, appSession, scope).changes
                list.loadMore()
                val following = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    followLibrary(changes, emptyFlow<Unit>(), follow = { change ->
                        change.outdates(LibraryKind.ALBUMS, list.state.value.items, SortOrder.NAME_A_TO_Z, likedOnly = true).also { list.change { items -> items.after(change) } }
                    }, readAgain = { list.refresh() })
                }
                val unliked = list.state.value.items.first()
                val other = MaClient(KtorSocketFactory(http), scope)
                val otherSession = MaSession(other, SettingsSessionStore(MapSettings()), "casaamp-dev-other", scope)
                otherSession.start()
                otherSession.signIn("http://127.0.0.1:${on.boundPort}", DEV_USERNAME, DEV_PASSWORD)
                val likes = Likes(other, otherSession, scope)
                likes.toggle(unliked)
                list.state.awaitFirst { page -> page.items.none { it.uri == unliked.uri } }
                likes.like(unliked)
                list.state.awaitFirst { page -> page.items.any { it.uri == unliked.uri } }
                following.cancel()
                other.disconnect()
            }
        }
    }

    @Test
    fun theNewestEpisodesGoWithTheirPodcastThoughTheServerKeepsThem() = devTest {
        withSession(DevServer(0, serverVersion = "2.11.2")) { app, appSession ->
            val repository = LibraryRepository(app)
            val row = HomeRows(app).read().single { it.itemId == "latest_episodes" }
            val podcast = repository.library(LibraryKind.PODCASTS, 0, 10).items.first { it.itemId == "1" }
            suspend fun shows() = repository.rowItems(row).items.map { it.podcast?.name }
            assertTrue(podcast.name in shows())
            LibraryMembers(app, appSession, scope).remove(podcast)
            assertTrue(shows().run { isNotEmpty() && podcast.name !in this })
        }
    }

    @Test
    fun whatEndsIsHeardOfAndIsTheFirstOfWhatWasPlayed() = devTest {
        signIn()
        val played = scope.async(start = CoroutineStart.UNDISPATCHED) { LibraryMembers(client, session, scope).changes.filterIsInstance<LibraryChange.Played>().first() }
        val track = library.library(LibraryKind.TRACKS, 0, 1).items.single()
        plays(track.uri)
        client.call("player_queues/seek", buildJsonObject { put("queue_id", DevWorld.KITCHEN); put("position", track.duration - 1) })
        assertEquals(track.uri, played.await().item.uri)
        val row = HomeRows(client).read().single { it.itemId == "recently_played" }
        assertEquals(track.uri, library.rowItems(row).items.first().uri)
    }

    @Test
    fun from211APlaylistCanBeAnotherUsersToRemove() = devTest {
        val server211 = DevServer(0, serverVersion = "2.11.1")
        withSession(server211) { other, otherSession ->
            val lists = LibraryRepository(other)
            val members = LibraryMembers(other, otherSession, scope)
            suspend fun offered(id: String) = members.known.value.changeable(lists.item(MediaType.PLAYLIST, id, "library"), offersRemoval = true)
            members.known.awaitFirst { it != KnownMembers() }
            assertEquals(true, offered("5"))
            otherSession.use(DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD, on = server211)
            val owned = lists.item(MediaType.PLAYLIST, "5", "library")
            members.known.awaitFirst { it.changeable(owned, offersRemoval = true) == null }
            assertEquals(true, offered("4"))
            assertEquals(22, errorCodeOf { members.remove(owned) })
            assertTrue(lists.editablePlaylists().none { it.itemId == "5" })
        }
    }

    @Test
    fun from211TheEndOfTheQueueIsBeforeWhatAutoplayAdded() = devTest {
        suspend fun expectPlace(version: String, place: Int) = withServer(DevServer(0, serverVersion = version)) { other ->
            suspend fun items() = other.call("player_queues/items", buildJsonObject { put("queue_id", DevWorld.BEDROOM) }) as JsonArray
            val moved = (items()[2] as JsonObject).getValue("queue_item_id")
            other.call("player_queues/move_item_end", buildJsonObject { put("queue_id", DevWorld.BEDROOM); put("queue_item_id", moved) })
            assertEquals(place, items().indexOfFirst { (it as JsonObject)["queue_item_id"] == moved })
        }
        expectPlace("2.10.16", 5)
        expectPlace("2.11.1", 3)
    }

    @Test
    fun from211EachUserHasLikesOfTheirOwn() = devTest {
        withServer(DevServer(0, serverVersion = "2.11.1")) { other ->
            val track = LibraryRepository(other).library(LibraryKind.TRACKS, 0, 1, likedOnly = true).items.single()
            val event = scope.async(start = CoroutineStart.UNDISPATCHED) { other.events.first { it.event == "favorite_updated" } }
            other.call("music/favorites/set_item", buildJsonObject { put("item", track.uri); put("favorite", JsonNull) })
            assertEquals(track.uri, event.await().objectId)
            assertNull(LibraryRepository(other).item(MediaType.TRACK, track.itemId, "library").favorite)
            other.call("music/favorites/set_item", buildJsonObject { put("item", track.uri); put("favorite", false) })
            assertEquals(false, LibraryRepository(other).item(MediaType.TRACK, track.itemId, "library").favorite)
        }
    }

    /* The real server's queue keeps the items with the favorites of the user who queued them, for whoever hears of it. */
    @Test
    fun aQueueCarriesTheLikesOfWhoFilledIt() = devTest {
        withServer(DevServer(0, serverVersion = "2.11.1")) { other ->
            val tracks = LibraryRepository(other).library(LibraryKind.TRACKS, 0, 100).items
            suspend fun toldAfterPlaying(uri: String): JsonElement? = coroutineScope {
                val event = async(start = CoroutineStart.UNDISPATCHED) {
                    other.events.first { it.event == "queue_updated" && it.objectId == DevWorld.KITCHEN && playedIn(it.data)?.get("uri") == JsonPrimitive(uri) }
                }
                other.call("player_queues/play_media", buildJsonObject { put("queue_id", DevWorld.KITCHEN); put("media", uri) })
                playedIn(event.await().data)?.get("favorite")
            }
            assertEquals(JsonNull, toldAfterPlaying(tracks.first { it.favorite == null }.uri))
            assertEquals(JsonPrimitive(true), toldAfterPlaying(tracks.first { it.favorite == true }.uri))
            val disliked = tracks.last { it.favorite == null }.uri
            other.call("music/favorites/set_item", buildJsonObject { put("item", disliked); put("favorite", false) })
            assertEquals(JsonPrimitive(false), toldAfterPlaying(disliked))
        }
    }

    private fun playedIn(queue: JsonElement?): JsonObject? = ((queue as? JsonObject)?.get("current_item") as? JsonObject)?.get("media_item") as? JsonObject

    @Test
    fun tracksGoToPlaylistsThatCanBeEditedAndAQueueBecomesOne() = devTest {
        signIn()
        val playlists = library.editablePlaylists()
        assertEquals(8, playlists.size)
        assertTrue(playlists.none { it.name.startsWith("Quill & Ink") })
        val playlist = playlists.first { it.name == "Seven Small Studies" }
        val held = library.playlistTracks(playlist.itemId, "library").map { it.uri }
        val track = library.library(LibraryKind.TRACKS, 0, 100).items.first { it.uri !in held }
        repeat(2) { library.addToPlaylist(playlist, track) }
        assertEquals(held + track.uri, library.playlistTracks(playlist.itemId, "library").map { it.uri })

        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.nowPlaying.awaitFirst { it?.queueId == DevWorld.LIVING_ROOM }
        assertTrue(speaker.saveQueue("Queue of today"))
        val saved = library.editablePlaylists().first { it.name == "Queue of today" }
        assertEquals(queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.uri }, library.playlistTracks(saved.itemId, "library").map { it.uri })
        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD)
        assertEquals(22, errorCodeOf { library.addToPlaylist(playlist, track) })
    }

    @Test
    fun genresAreListedOpenedAndPlayed() = devTest {
        signIn()
        val genres = library.library(LibraryKind.GENRES, 0, 100).items
        assertEquals(5, genres.size)
        val folk = genres.first { it.name == "Folk" }
        assertEquals("Folk", library.item(MediaType.GENRE, folk.itemId, folk.provider).name)
        val shelves = library.genreShelves(folk.itemId, folk.provider)
        assertEquals(listOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK, MediaType.PLAYLIST, MediaType.RADIO), shelves.map { it.type })
        selectSpeaker(DevWorld.LIVING_ROOM)
        speaker.playMedia(listOf(folk.uri), PlayOption.REPLACE)
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.itemCount == shelves.first { shelf -> shelf.type == MediaType.TRACK }.items.size }
    }

    @Test
    fun playRadioPlaysTheStation() = devTest {
        signIn()
        selectSpeaker(DevWorld.LIVING_ROOM)
        val radio = library.library(LibraryKind.RADIO, 0, 10).items.first()
        speaker.playMedia(listOf(radio.uri), PlayOption.REPLACE)
        val playing = speaker.nowPlaying.awaitFirst { it?.title == radio.name }!!
        assertTrue(playing.isPlaying)
        assertEquals(listOf(MediaType.RADIO), queueItems(DevWorld.LIVING_ROOM).map { it.mediaItem?.mediaType })
        val notAUri = buildJsonObject {
            put("queue_id", DevWorld.LIVING_ROOM)
            put("media", "not a uri")
            put("option", "play")
        }
        assertEquals(14, errorCodeOf { client.call("player_queues/play_media", notAUri) })
        assertEquals(2, errorCodeOf { speaker.playMedia(listOf("library://album/99999"), PlayOption.PLAY) })
    }

    @Test
    fun aTappedTagPlaysOnItsSpeakerAndAnotherMovesTheMusic() = devTest {
        signIn()
        val taps = TagTaps(session, players, queues, speaker)
        val album = library.library(LibraryKind.ALBUMS, 0, 1).items.first()
        assertEquals(TapResult.PLAYING, taps.act(decodePlayTag(encodePlayTag(PlayTag(album.uri, DevWorld.KITCHEN, 30))!!))?.result)
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.KITCHEN && it.isPlaying }
        players.players.awaitFirst { all -> all.first { it.playerId == DevWorld.KITCHEN }.volumeLevel == 30 }
        assertEquals(2, errorCodeOf { taps.act(PlayTag("library://album/99999", DevWorld.LIVING_ROOM)) })
        assertEquals(DevWorld.KITCHEN, speaker.selected.value?.playerId)
        assertEquals(TapResult.MOVED, taps.act(PlayTag(speaker = DevWorld.LIVING_ROOM))?.result)
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM && it.isPlaying }
    }

    @Test
    fun theSongAStationPlaysCanBeLiked() = devTest {
        signIn()
        withServer(DevServer(0, serverVersion = "2.11.1")) { other ->
            suspend fun songOf(station: Int, libraryOnly: Boolean): MediaItem? {
                other.call("player_queues/play_media", buildJsonObject { put("queue_id", DevWorld.LIVING_ROOM); put("media", "library://radio/$station"); put("option", "replace") })
                return other.itemOrNull("players/currently_playing_track", buildJsonObject { put("player_id", DevWorld.LIVING_ROOM); put("library_only", libraryOnly) })
            }
            assertEquals("library", songOf(1, libraryOnly = true)?.provider)
            assertNull(songOf(2, libraryOnly = true))
            val onSpotify = songOf(2, libraryOnly = false)!!
            other.call("music/favorites/set_item", buildJsonObject { put("item", onSpotify.uri); put("favorite", true) })
            assertEquals(true, songOf(2, libraryOnly = true)?.favorite)
            assertNull(songOf(3, libraryOnly = false))
            assertNull(songOf(4, libraryOnly = false))
        }
    }

    @Test
    fun radioNeverRunsOut() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        world.playMedia(DevWorld.BEDROOM, JsonPrimitive("library://radio/1"), "replace", null)
        now += 3_600
        world.tick()
        val queue = queueOf(world, DevWorld.BEDROOM)
        assertEquals(PlaybackState.PLAYING, queue.state)
        assertEquals(0, queue.currentIndex)
    }

    @Test
    fun lyricsSyncedPlainAndNone() = devTest {
        signIn()
        val lyrics = LyricsRepository(client, { baseUrl })
        suspend fun synced(id: String) = (lyrics.lyrics(id, "library") as Lyrics.Synced).lines
        assertEquals(6, synced("1").size)
        assertTrue(lyrics.lyrics("2", "library") is Lyrics.Plain)
        assertEquals(Lyrics.None, lyrics.lyrics("3", "library"))
        val awkward = synced("4")
        assertEquals(awkward.sortedBy { it.timeMs }, awkward)
        assertEquals(2, awkward.count { it.text == "Oh, the lantern keeps the time" })
        assertEquals(2, awkward.count { it.text.isEmpty() })
        assertEquals(750, awkward.first().timeMs)
        assertEquals(4, synced("5").size)
        assertEquals(4, synced("6").size)
        assertEquals(Lyrics.Plain("Compass in a coat pocket\npointing at the bakery"), lyrics.lyrics("7", "library"))
        assertEquals(listOf(2_000L, 5_500L, 9_250L, 13_000L), synced("8").map { it.timeMs })

        val long = synced(LONG_TRACK_ID)
        assertEquals(LONG_TRACK_SECONDS, library.item(MediaType.TRACK, LONG_TRACK_ID, "library").duration)
        assertTrue(long.zipWithNext { a, b -> b.timeMs - a.timeMs }.all { it in 3_000..5_000 })
        assertTrue(long.size > 45 && long.last().timeMs < LONG_TRACK_SECONDS * 1_000L)

        val showcase = synced(SHOWCASE_TRACK_ID)
        val showcaseTrack = library.item(MediaType.TRACK, SHOWCASE_TRACK_ID, "library")
        assertEquals(SHOWCASE_TRACK_SECONDS, showcaseTrack.duration)
        assertEquals("Hollow Gardens", showcaseTrack.album?.name)
        assertEquals(19, showcase.size)

        fun metadataOf(track: JsonObject) = track.getValue("metadata").jsonObject.let { it["lyrics"] to it["lrc_lyrics"] }
        val stored = trackJson("4")
        assertEquals(JsonNull to JsonPrimitive(storedLyrics.getValue("4").lrc), metadataOf(stored))
        val lookedUp = trackJson("6")
        assertEquals(JsonNull to JsonNull, metadataOf(lookedUp))
        val reply = client.call("metadata/get_track_lyrics", buildJsonObject { put("track", lookedUp) })!!.jsonArray
        assertEquals(2, reply.size)
        val nothing = client.call("metadata/get_track_lyrics", buildJsonObject { put("track", trackJson("3")) })
        assertEquals(JsonArray(listOf(JsonNull, JsonNull)), nothing)
    }

    @Test
    fun aSecondInstanceAcceptsTheSameToken() = devTest {
        val second = DevServer(0).apply { start() }
        try {
            signIn()
            val otherUrl = "http://127.0.0.1:${second.boundPort}"
            assertEquals(ChangeAddressResult.Success, session.changeAddress(otherUrl))
            assertEquals(otherUrl, (session.state.value as SessionState.Ready).baseUrl)
            assertTrue(players.players.awaitFirst { it.isNotEmpty() }.isNotEmpty())
        } finally {
            second.stop()
        }
    }

    private suspend fun trackJson(itemId: String): JsonObject = client.call(
        "music/tracks/get",
        buildJsonObject {
            put("item_id", itemId)
            put("provider_instance_id_or_domain", "library")
        },
    )!!.jsonObject

    private fun queueOf(world: DevWorld, queueId: String): PlayerQueue =
        decodeList<PlayerQueue>(world.queues()).single { it.queueId == queueId }

    @Test
    fun statisticsTellEachUsersOwnListening() = devTest {
        val statistics = StatisticsRepository(client, library, timeZone = { "Europe/Amsterdam" })
        signIn(on = newer.value)
        val month = statistics.listening(StatsPeriod.LAST_30_DAYS)
        assertTrue(month.plays.size in 31..32)
        assertEquals(10, month.topTracks.size)
        assertEquals(10, month.topArtists.size)
        assertEquals(10, month.topAlbums.size)
        assertEquals(month.topTracks.sortedByDescending { it.plays }, month.topTracks)
        assertEquals(month.topArtists.map { it.artist }, statistics.homeArtists())
        assertTrue(statistics.withArtists(month.topTracks).all { it.item.artistNames.isNotEmpty() })
        val all = statistics.listening(StatsPeriod.ALL_TIME)
        assertTrue(all.totalPlays > month.totalPlays)
        assertTrue(statistics.firstDay()!!.startsWith(all.plays.first().date))
        assertEquals(LibraryTotals(artists = 24, albums = library.count(LibraryKind.ALBUMS), tracks = library.count(LibraryKind.TRACKS), playlists = 9), statistics.libraryTotals())

        session.use(DEV_GUEST_USERNAME, DEV_GUEST_PASSWORD, on = newer.value)
        assertTrue(statistics.listening(StatsPeriod.ALL_TIME).totalPlays in 1 until all.totalPlays)
        session.use(DEV_VISITOR_USERNAME, DEV_VISITOR_PASSWORD, on = newer.value)
        assertEquals(0, statistics.listening(StatsPeriod.ALL_TIME).totalPlays)
        assertNull(statistics.firstDay())
    }

    @Test
    fun before211TheNewCommandsAreUnknownAndTheirArgumentsIgnored() = devTest {
        signIn()
        val statistics = StatisticsRepository(client, library, timeZone = { "UTC" })
        assertFailsWith<StatisticsUnsupportedException> { statistics.listening(StatsPeriod.LAST_7_DAYS) }
        listOf("music/favorites/set_item", "music/albums/letter_index", "music/artists/artist_appears_on", "players/currently_playing_track")
            .forEach { command -> assertEquals(12, errorCodeOf { client.call(command) }, command) }
        assertEquals(999, errorCodeOf { players.setSleepTimer(DevWorld.LIVING_ROOM, SleepTimer.EndOfTrack) })
        suspend fun albums(favorite: Boolean?) = decodeList<MediaItem>(
            client.call("music/albums/library_items", buildJsonObject { favorite?.let { put("favorite", it) }; put("order_by", "no_such_order") }),
        )
        assertEquals(albums(null).size - albums(true).size, albums(false).size)
    }

    @Test
    fun before211TheAppOffersOnlyWhatTheServerHas() = devTest {
        signIn()
        selectSpeaker(DevWorld.BEDROOM)
        speaker.watchQueue(true)
        speaker.queueList.awaitFirst { it?.autoplay == Autoplay(enabled = true, at = 6) }
        speaker.toggleAutoplay()
        assertEquals(6, speaker.queueList.awaitFirst { it?.autoplay?.enabled == false }?.items?.size)
        assertTrue(library.appearsOn("3", "library").isEmpty())
        assertTrue(library.artistTopTracks("3", "library").tracks.none { it.provider == "external" })
        assertFalse(speaker.canStopAtEnd.value)
    }

    private val signInCalls = SignInCalls(client, "CasaAmp on Test", offersApproval = true, offersHomeAssistant = true)
    private val browser = HttpClient(OkHttp) { followRedirects = false }

    private fun DevServer.checked() = CheckedServer(address, "CasaAmp Dev", DEV_SERVER_ID)

    private suspend fun offerOf(other: DevServer) = started(other) { signInCalls.offer(it.checked()) }

    private suspend fun <T> started(other: DevServer, block: suspend (DevServer) -> T): T {
        other.start()
        return try {
            block(other)
        } finally {
            other.stop()
        }
    }

    @Test
    fun aServerOffersTheWaysToSignInOfItsVersion() = devTest {
        val homeAssistant = listOf(BrowserMethod("homeassistant", "Home Assistant"))
        assertEquals(SignInOffer(), offerOf(DevServer(0)))
        assertEquals(SignInOffer(inBrowser = homeAssistant), offerOf(DevServer(0, homeAssistant = true)))
        assertEquals(SignInOffer(inBrowser = homeAssistant), offerOf(DevServer(0, serverVersion = "2.11.2", homeAssistant = true)))
        assertEquals(SignInOffer(approval = true), offerOf(DevServer(0, serverVersion = "2.12.0")))
        assertEquals(SignInOffer(password = false, inBrowser = homeAssistant, approval = true), offerOf(DevServer(0, serverVersion = "2.12.0", passwords = false)))
    }

    /* Follows what the fake Home Assistant shows, and returns the address the browser goes back to. */
    private suspend fun browse(authorizationUrl: String, choice: String): Url {
        fun String.linkTo(label: String) = Regex("""<a href="([^"]*)">([^<]*)</a>""").findAll(this).single { it.groupValues[2] == label }.groupValues[1].replace("&amp;", "&")
        val login = browser.get(authorizationUrl).bodyAsText()
        val callback = browser.get(URLBuilder(authorizationUrl).takeFrom(login.linkTo(choice)).build())
        return Url(callback.headers["Location"] ?: callback.bodyAsText().linkTo("Go on"))
    }

    private val returnAddress = "http://127.0.0.1:40001/CODE0001/return"

    private suspend fun signsInThroughHomeAssistant(other: DevServer) = started(other) { on ->
        val method = signInCalls.offer(on.checked())!!.inBrowser.single()
        val attempt = signInCalls.begin(on.checked(), method, returnAddress)!!
        val back = browse(attempt.authorizationUrl, "Sign in as guest")
        assertTrue("$back".startsWith("$returnAddress/"))
        assertNull(attempt.read("made-up", back.encodedQuery))
        val returned = attempt.read(back.encodedPath.substringAfterLast('/'), back.encodedQuery)!!
        val token = signInCalls.finish(on.checked(), returned)!!
        session.start()
        assertEquals(SignInResult.Success, session.signInWithToken(on.address, DEV_SERVER_ID, token))
        assertEquals("guest", session.state.filterIsInstance<SessionState.Ready>().first().username)
        assertEquals(1, session.accounts.value.size)
        returned
    }

    @Test
    fun aSignInThroughHomeAssistantReturnsATokenBeforeOneTimeCodes() = devTest {
        assertIs<BrowserReturn.Token>(signsInThroughHomeAssistant(DevServer(0, homeAssistant = true)))
    }

    @Test
    fun from211ASignInThroughHomeAssistantReturnsAToken() = devTest {
        assertIs<BrowserReturn.Token>(signsInThroughHomeAssistant(DevServer(0, serverVersion = "2.11.2", homeAssistant = true)))
    }

    @Test
    fun aSignInThroughHomeAssistantReturnsAOneTimeCode() = devTest {
        started(DevServer(0, serverVersion = "2.12.0", passwords = false)) { on ->
            val attempt = signInCalls.begin(on.checked(), BrowserMethod("homeassistant", "Home Assistant"), returnAddress)!!
            val back = browse(attempt.authorizationUrl, "Sign in as guest")
            val returned = assertIs<BrowserReturn.Code>(attempt.read(back.encodedPath.substringAfterLast('/'), back.encodedQuery))
            assertNotNull(signInCalls.finish(on.checked(), returned))
            assertNull(signInCalls.finish(on.checked(), returned))
        }
        assertIs<BrowserReturn.Code>(signsInThroughHomeAssistant(DevServer(0, serverVersion = "2.12.0", passwords = false)))
    }

    @Test
    fun aSignInCanceledAtHomeAssistantComesBackRefused() = devTest {
        started(DevServer(0, serverVersion = "2.12.0", homeAssistant = true)) { on ->
            val attempt = signInCalls.begin(on.checked(), BrowserMethod("homeassistant", "Home Assistant"), returnAddress)!!
            val back = browse(attempt.authorizationUrl, "Cancel")
            assertEquals(BrowserReturn.Refused, attempt.read(back.encodedPath.substringAfterLast('/'), back.encodedQuery))
        }
    }

    @Test
    fun withPasswordsOffOnlyAnAdministratorSignsInWithOne() = devTest {
        started(DevServer(0, serverVersion = "2.12.0", passwords = false)) { on ->
            session.start()
            assertEquals(SignInResult.Failed(SignInError.WRONG_CREDENTIALS), session.signIn(on.address, "guest", "guest"))
            assertEquals(SignInResult.Success, session.signIn(on.address, "demo", "demo"))
        }
    }

    @Test
    fun aDeviceIsSignedInByWhoeverApprovesIt() = devTest {
        started(DevServer(0, serverVersion = "2.12.0")) { on ->
            val signIn = ApprovalSignIn(signInCalls, scope, {})
            signIn.start(on.checked())
            val waiting = signIn.state.filterIsInstance<ApprovalSignIn.State.Waiting>().first()
            assertEquals("${on.address}/?user_code=${waiting.userCode}", waiting.link)
            withApprover(on) { approver ->
                val typed = buildJsonObject { put("user_code", waiting.userCode.lowercase().chunked(4).joinToString("-")) }
                assertEquals("CasaAmp on Test", approver.call("auth/device/get", typed)!!.jsonObject["device_name"]!!.jsonPrimitive.content)
                approver.call("auth/device/approve", typed)
                assertEquals(3, errorCodeOf { approver.call("auth/device/get", typed) })
            }
            val handover = signIn.tokens.first()
            session.start()
            assertEquals(SignInResult.Success, session.signInWithToken(on.address, DEV_SERVER_ID, handover.token))
            assertEquals("demo", session.state.filterIsInstance<SessionState.Ready>().first().username)
        }
    }

    @Test
    fun aDeviceThatIsDeniedOrLeftAloneIsNotSignedIn() = devTest {
        started(DevServer(0, serverVersion = "2.12.0")) { on ->
            val signIn = ApprovalSignIn(signInCalls, scope, {})
            signIn.start(on.checked())
            val code = signIn.state.filterIsInstance<ApprovalSignIn.State.Waiting>().first().userCode
            withApprover(on) { it.call("auth/device/deny", buildJsonObject { put("user_code", code) }) }
            assertEquals(SignInStop.REFUSED, signIn.state.filterIsInstance<ApprovalSignIn.State.Stopped>().first().why)
        }
        started(DevServer(0, serverVersion = "2.12.0", approvalSeconds = 1)) { on ->
            val signIn = ApprovalSignIn(signInCalls, scope, {})
            signIn.start(on.checked())
            assertEquals(SignInStop.EXPIRED, signIn.state.filterIsInstance<ApprovalSignIn.State.Stopped>().first().why)
        }
    }

    @Test
    fun approvalIsNoCommandBeforeItsVersion() = devTest {
        started(DevServer(0, serverVersion = "2.11.2")) { on ->
            val signIn = ApprovalSignIn(signInCalls, scope, {})
            signIn.start(on.checked())
            assertEquals(SignInStop.FAILED, signIn.state.filterIsInstance<ApprovalSignIn.State.Stopped>().first().why)
        }
    }

    private suspend fun withApprover(on: DevServer, block: suspend (MaClient) -> Unit) {
        val approver = MaClient(KtorSocketFactory(http), scope)
        val signedIn = MaSession(approver, SettingsSessionStore(MapSettings()), "casaamp-dev-approver", scope)
        signedIn.start()
        assertEquals(SignInResult.Success, signedIn.signIn(on.address, "demo", "demo"))
        signedIn.state.awaitFirst { it is SessionState.Ready }
        block(approver)
        approver.disconnect()
    }

    private suspend fun MaSession.use(username: String, password: String, on: DevServer = server) {
        leave()
        assertEquals(SignInResult.Success, signIn(on.address, username, password))
        state.awaitFirst { it is SessionState.Ready }
    }

    private suspend fun LibraryRepository.count(kind: LibraryKind) = library(kind, 0, 1_000).rawSize

    private suspend fun signIn(on: DevServer = server) {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(on.address, "demo", "demo"))
        session.state.awaitFirst { it is SessionState.Ready }
    }

    private suspend fun selectSpeaker(playerId: String) {
        speaker.speakers.awaitFirst { list -> list.any { it.playerId == playerId } }
        speaker.select(playerId)
        speaker.selected.awaitFirst { it?.playerId == playerId }
    }

    private suspend fun connectWithoutAuth(): ConnectionState.Connected {
        client.connect(ServerAddress.parse(baseUrl)!!)
        return client.state.filterIsInstance<ConnectionState.Connected>().first()
    }

    private suspend fun withServer(other: DevServer, block: suspend (MaClient) -> Unit) = withSession(other) { client, _ -> block(client) }

    private suspend fun withSession(other: DevServer, block: suspend (MaClient, MaSession) -> Unit) {
        other.start()
        val otherClient = MaClient(KtorSocketFactory(http), scope)
        val otherSession = MaSession(otherClient, SettingsSessionStore(MapSettings()), "casaamp-dev-test", scope)
        try {
            otherSession.start()
            assertEquals(SignInResult.Success, otherSession.signIn("http://127.0.0.1:${other.boundPort}", "demo", "demo"))
            otherSession.state.awaitFirst { it is SessionState.Ready }
            block(otherClient, otherSession)
        } finally {
            other.stop()
        }
    }

    private fun partyServers() = listOf("2.10.16", "2.11.2").map { DevServer(0, partyPlugin = true, serverVersion = it) }

    @Test
    fun aHostSeesTheGuestsLinkAndTheirSongs() = devTest {
        partyServers().forEach { other ->
            withParty(other) { party, client ->
                party.offered.first { it }
                val code = party.code.filterIsInstance<PartyCode.Ready>().first()
                assertEquals("${other.address}/?join=DEV234", code.url)
                assertEquals("Living Room", code.speakerName)
                val items = decodeList<QueueItem>(client.call("player_queues/items", buildJsonObject { put("queue_id", DevWorld.LIVING_ROOM) }))
                assertEquals(
                    List(4) { null } + listOf(PartyMark.BOOSTED, PartyMark.GUEST, PartyMark.GUEST) + List(7) { null },
                    items.map { partyMarkOf(it, partyOn = true) },
                )
            }
        }
    }

    @Test
    fun thePartyFollowsItsSettings() = devTest {
        partyServers().forEach { other ->
            withParty(other) { party, _ ->
                party.offered.first { it }
                other.party.remoteId = "MA-DEV"
                other.party.player = DevWorld.KITCHEN
                val remote = party.code.filterIsInstance<PartyCode.Ready>().first()
                assertEquals("https://app.music-assistant.io/?remote_id=MA-DEV&join=DEV234", remote.url)
                assertEquals("Kitchen", remote.speakerName)
                other.party.externalUrl = "https://music.example.com"
                assertEquals("https://music.example.com/?join=DEV234", party.code.filterIsInstance<PartyCode.Ready>().first().url)
                other.setGuestAccess(false)
                party.offered.first { !it }
                assertEquals(PartyCode.Failed, party.code.first { it != PartyCode.Loading })
                other.setGuestAccess(true)
                party.offered.first { it }
                other.unloadProvider("party")
                party.offered.first { !it }
            }
        }
    }

    @Test
    fun withoutGuestAccessOnlyANewerServerNamesThePartysSpeaker() = devTest {
        val answers = partyServers().map { other ->
            other.party.guestAccess = false
            var answer: String? = null
            withServer(other) { client -> answer = client.call("party/player")?.jsonPrimitive?.contentOrNull }
            answer
        }
        assertEquals(listOf(null, DevWorld.LIVING_ROOM), answers)
    }

    @Test
    fun withoutThePluginItsCommandsAreUnknown() = devTest {
        signIn()
        assertEquals(12, errorCodeOf { client.call("party/url") })
        assertEquals(12, errorCodeOf { client.call("party/player") })
    }

    private suspend fun withParty(other: DevServer, block: suspend (PartyRepository, MaClient) -> Unit) = withSession(other) { client, session ->
        val players = PlayersRepository(client, session, scope).players
        players.first { it.isNotEmpty() }
        block(PartyRepository(client, session, ProvidersRepository(client, session, scope).names, players, scope), client)
    }

    private suspend fun playlistTrackFrames(playlistId: String, limit: Int?, on: DevServer = server): List<Int> = signedInSocket(on) {
        request("3", "music/playlists/playlist_tracks") {
            put("item_id", playlistId)
            put("provider_instance_id_or_domain", "library")
            limit?.let { put("limit", it) }
        }
        val sizes = mutableListOf<Int>()
        do {
            val reply = receiveUntil("3").last()
            sizes += reply.getValue("result").jsonArray.size
        } while (reply["partial"]?.jsonPrimitive?.boolean == true)
        sizes
    }

    private suspend fun DefaultClientWebSocketSession.request(messageId: String, command: String, args: JsonObjectBuilder.() -> Unit = {}) {
        val message = buildJsonObject {
            put("message_id", messageId)
            put("command", command)
            put("args", buildJsonObject(args))
        }
        send(Frame.Text(message.toString()))
    }

    /* Every message up to and with the next reply to this one. */
    private suspend fun DefaultClientWebSocketSession.receiveUntil(messageId: String): List<JsonObject> {
        val messages = mutableListOf<JsonObject>()
        do {
            val text = (incoming.receive() as? Frame.Text)?.readText() ?: continue
            messages += maJson.parseToJsonElement(text).jsonObject
        } while (messages.lastOrNull()?.get("message_id")?.jsonPrimitive?.content != messageId)
        return messages
    }

    private suspend fun <T> signedInSocket(on: DevServer = server, block: suspend DefaultClientWebSocketSession.() -> T): T {
        val socket = http.webSocketSession("ws://127.0.0.1:${on.boundPort}/ws")
        try {
            socket.request("1", "auth/login") {
                put("username", "demo")
                put("password", "demo")
            }
            val token = socket.receiveUntil("1").last().getValue("result").jsonObject.getValue("access_token").jsonPrimitive.content
            socket.request("2", "auth") { put("token", token) }
            socket.receiveUntil("2")
            return socket.block()
        } finally {
            socket.close()
        }
    }

    private suspend fun queueItems(queueId: String): List<QueueItem> = queues.items(queueId, 0)

    private suspend fun errorCodeOf(block: suspend () -> Unit): Int {
        try {
            block()
        } catch (e: MaException) {
            return e.errorCode
        }
        fail("expected an error reply")
    }

    private suspend fun SelectedSpeaker.awaitChoice(playerId: String, membership: Membership): GroupChoice =
        group.map { shown -> shown?.choices.orEmpty().firstOrNull { it.player.playerId == playerId && it.membership == membership } }
            .filterNotNull()
            .first()

    private suspend fun PlayersRepository.awaitPlayer(playerId: String, predicate: (Player) -> Boolean): Player =
        players.awaitFirst { list -> list.any { it.playerId == playerId && predicate(it) } }.single { it.playerId == playerId }

    private suspend fun <T> Flow<T>.awaitFirst(predicate: (T) -> Boolean): T = first(predicate)

    private fun devTest(block: suspend () -> Unit) = runBlocking { withTimeout(30.seconds) { block() } }

    @Test
    fun aListOfArtistsSendsTheFirstThumbAloneLikeTheRealServer() = devTest {
        signIn()
        val listed = client.call("music/artists/library_items", buildJsonObject { put("search", "Junebug") })!!.jsonArray.map { it.jsonObject }.single { it.getValue("name").jsonPrimitive.content == "Junebug Paraffin" }
        assertEquals(listOf("thumb"), decodeList<MediaItem>(JsonArray(listOf(listed))).single().metadata?.images?.map { it.type })
        val read = library.item(MediaType.ARTIST, listed.getValue("item_id").jsonPrimitive.content, "library")
        assertEquals(listOf("thumb", "fanart"), read.metadata?.images?.map { it.type })
    }
}
