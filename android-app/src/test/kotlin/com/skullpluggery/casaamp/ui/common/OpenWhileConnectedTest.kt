package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.audio.PathFixes
import com.skullpluggery.casaamp.core.car.CarCatalog
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryMembers
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.ListenedLog
import com.skullpluggery.casaamp.core.library.PlayingLikes
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsRepository
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.party.PartyRepository
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.players.SpeakerSettings
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.StoredAccounts
import com.skullpluggery.casaamp.core.session.StoredSession
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import com.skullpluggery.casaamp.core.tags.TagTaps
import com.skullpluggery.casaamp.playback.Harness
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sun.misc.Unsafe
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val ALBUM = """{"item_id":"1","provider":"library","name":"Slow Tide","uri":"library://album/1","media_type":"album","album_type":"album","year":2001}"""
private const val TRACK = """{"item_id":"2","provider":"library","name":"Neon Rain","uri":"library://track/2","media_type":"track","duration":215,"metadata":{"lyrics":"One line"}}"""
private const val PLAYER = """{"player_id":"living","name":"Living Room","available":true,"active_source":"living"}"""
private const val QUEUE = """{"queue_id":"living","active":true,"items":1,"state":"playing","elapsed_time":4,"elapsed_time_last_updated":0,
    "current_item":{"queue_id":"living","queue_item_id":"q1","name":"Neon Rain","duration":215,"media_item":$TRACK}}"""
private const val PROVIDER = """{"type":"music","domain":"files","name":"Files","instance_id":"files--1","available":true,"supported_features":["browse"]}"""

/* Has an answer to every question at once. */
private class QuickSocket : MaSocket {
    private val frames = Channel<String>(Channel.UNLIMITED).apply { trySend("""{"server_id":"srv","server_version":"2.11.1","schema_version":133}""") }
    override val incoming = frames.receiveAsFlow()

    override suspend fun send(text: String) {
        val frame = Json.parseToJsonElement(text).jsonObject
        val command = frame.getValue("command").jsonPrimitive.content
        val result = when {
            command == "auth" -> """{"authenticated":true,"user":{"username":"dev"}}"""
            command == "time" -> "0"
            command == "players/all" -> "[$PLAYER]"
            command == "player_queues/all" -> "[$QUEUE]"
            command == "providers" -> "[$PROVIDER]"
            command == "music/recommendations" -> """[{"item_id":"recently_played","provider":"recommendations","name":"Recently played","enabled_by_default":true}]"""
            command == "music/search" -> """{"albums":[$ALBUM]}"""
            command == "music/browse" -> """[{"item_id":"root","provider":"files--1","name":"Files","uri":"files--1://folder/","media_type":"folder","path":"files--1://"}]"""
            command.endsWith("/count") -> "1"
            command == "music/tracks/get" -> TRACK
            command.endsWith("/get") -> ALBUM
            command.endsWith("_tracks") -> "[$TRACK]"
            command.startsWith("music/") || command.startsWith("statistics/") -> "[$ALBUM]"
            else -> "null"
        }
        frames.send("""{"message_id":${frame.getValue("message_id")},"result":$result}""")
    }

    override suspend fun close() {
        frames.close()
    }
}

/* On a device the main dispatcher runs what a model starts before its constructor is done, and with a connection already
   there that goes on to the first answer: state that is declared further down does not exist then. The models are made
   as the app makes them. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenWhileConnectedTest {
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class App(test: TestScope) {
        val scope = test.backgroundScope
        val dispatcher = UnconfinedTestDispatcher(test.testScheduler)
        val preferences = Preferences(MapSettings())
        val client = MaClient({ QuickSocket() }, scope)
        val session = MaSession(
            client,
            SettingsSessionStore(MapSettings()).apply { save(StoredSession("https://music.example.com", "dev", "tok-1", "srv").let { StoredAccounts(listOf(it), it.id) }) },
            "CasaAmp test",
            scope,
        )
        val clock = ServerClock(client, session, scope) { test.testScheduler.currentTime / 1000.0 }
        val players = PlayersRepository(client, session, scope)
        val queues = QueuesRepository(client, session, clock, scope)
        val speaker = SelectedSpeaker(players, queues, clock, session, MapSettings(), preferences, scope)
        val library = LibraryRepository(client, dispatcher)
        val homeRows = HomeRows(client, { session.accountId }, dispatcher)
        val providers = ProvidersRepository(client, session, scope, dispatcher)
        val members = LibraryMembers(client, session, scope)
        val statistics = StatisticsRepository(client, library, { "UTC" }, dispatcher)
        val lyrics = LyricsRepository(client, { session.state.value.baseUrl }, dispatcher)
        val tags = TagTaps(session, players, queues, speaker)
        val localSpeaker = Harness(test).speaker
        val fixes = PathFixes(client, session, players, queues, scope)

        init {
            session.start()
            assertIs<SessionState.Ready>(session.state.value)
            speaker.select("living")
        }

        fun playback(): PlaybackViewModel {
            val likes = Likes(client, session, scope)
            val catalog = CarCatalog(library, homeRows, { providers.names.value }) { preferences.accounts.of(session.accountId) }
            return PlaybackViewModel(
                speaker = speaker,
                localSpeaker = localSpeaker,
                pathFixes = fixes,
                likes = likes,
                playingLikes = PlayingLikes(client, likes, speaker.nowPlaying, scope),
                library = library,
                speakerSettings = SpeakerSettings(players, queues, fixes.scopes, session, scope),
                tags = tags,
                asked = CarPlayback(session, players, speaker, catalog, verify = { true }, soundsHere = flowOf(false), scope = scope),
                car = unusedCar(),
                listenedLog = ListenedLog(client, session, scope),
                members = members,
            )
        }

        /* Its constructor asks Android for the connection. */
        private fun unusedCar() = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
            .let { it.get(null) as Unsafe }
            .allocateInstance(CarConnected::class.java) as CarConnected
    }

    private fun <M : ViewModel> opening(model: App.() -> M, check: (M) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        check(App(this).model())
    }

    private fun page(type: MediaType, id: String) = Destination.Item(type, id, "library", "Card", "library://${type.name.lowercase()}/$id", null)

    private fun App.item(type: MediaType) = ItemViewModel(page(type, "1"), library, providers, preferences.accounts, session, members.changes)

    @Test fun home() = opening({ HomeViewModel(homeRows, library, statistics, session, members.changes) }) {
        val shelves = assertIs<Loadable.Ready<List<HomeShelf>>>(it.rows.value).value
        assertEquals(listOf("Slow Tide"), shelves.flatMap { shelf -> (shelf.items as Loadable.Ready).value.map { item -> item.name } })
    }

    @Test fun homeRowsPanel() = opening({ HomeRowsViewModel(homeRows).apply { read() } }) { assertIs<Loadable.Ready<*>>(it.ui.value.rows) }

    @Test fun row() = opening({
        val row = HomeRow("recently_played", "recommendations", "Recently played", null)
        RowViewModel(row, { offset, limit -> library.fullRow(row, offset, limit) }, session.state, members.changes)
    }) {
        assertEquals(false, it.page.value.loading)
    }

    @Test fun library() = LibraryKind.entries.forEach { kind ->
        opening({
            preferences.accounts.update(session.accountId) { it.withLibraryKind(kind) }
            LibraryViewModel(library, providers, preferences.accounts, session, members.changes)
        }) {
            assertEquals(kind, it.tab.value.kind)
            assertEquals(1, it.tab.value.page.items.size, "$kind")
        }
    }

    @Test fun folders() = opening({
        preferences.accounts.update(session.accountId) { it.withFolders() }
        BrowseViewModel(library, providers, preferences.accounts, session)
    }) { assertTrue(it.tab.value.selected) }

    @Test fun pages() = listOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK, MediaType.PLAYLIST, MediaType.PODCAST, MediaType.GENRE).forEach { type ->
        opening({ item(type) }) { assertIs<Loadable.Ready<*>>(it.tracks.value, "$type") }
    }

    @Test fun statistics() = opening({ StatsViewModel.of(statistics, preferences, session, members.changes) }) {
        assertNotNull(it.ui.value.library)
    }

    @Test fun search() = opening({
        SearchViewModel(library, providers, preferences.accounts, session, SavedStateHandle(mapOf("query" to "slow")), members.changes)
    }) { assertEquals("slow", it.query.text.toString()) }

    @Test fun lyricsOfWhatPlays() = opening({
        LyricsViewModel(
            nowPlaying = speaker.nowPlaying,
            server = session.state.map { it.baseUrl },
            showLyrics = preferences.showLyrics,
            newConnections = session.state::newConnections,
            fetch = lyrics::lyrics,
            accountId = session.accounts.map { session.accountId },
            preferences = preferences.accounts,
        )
    }) { assertIs<Lyrics.Plain>(it.lyrics.value.lyrics) }

    @Test fun hero() = opening({ HeroViewModel(library, session, speaker) }) { }

    @Test fun accounts() = opening({ AccountsViewModel(session) }) { assertEquals(false, it.signingIn.value) }

    @Test fun party() = opening({ PartyViewModel(PartyRepository(client, session, providers.names, players.players, scope)) }) { assertEquals(false, it.offered.value) }

    @Test fun settings() = opening({
        SettingsViewModel(
            session, preferences, localSpeaker.name, speaker.ownNowPlaying, flowOf(false), { true }, {}, {},
            serverSource = { emptyFlow() }, confirmServer = { true },
            localNetwork = LocalNetworkPermission(MapSettings()) { LocalNetworkAccess.NOT_NEEDED },
        )
    }) { assertIs<SessionState.Ready>(it.state.value) }

    @Test fun playback() = opening({ playback() }) { assertEquals("Neon Rain", it.nowPlaying.value?.title) }

    /* The tap that starts the app is there before the model that acts on it. */
    @Test fun playbackForATagThatWasTapped() = opening({
        tags.tap("not a tag")
        playback()
    }) { assertNotNull(it.message.value) }
}
