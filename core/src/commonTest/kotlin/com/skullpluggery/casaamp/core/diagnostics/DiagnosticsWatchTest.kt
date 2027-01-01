package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticsWatchTest {
    private val server = ServerInfo("srv", "2.11.1", 140, "Quillfield House")
    private val connection = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val den = Player("ma-den", name = "Zoë's Den", currentMedia = PlayerMedia(title = "Harbour Song"))
    private val players = MutableStateFlow(listOf(den))
    private val queues = MutableStateFlow(emptyMap<String, PlayerQueue>())
    private fun TestScope.ring() = LogRing { currentTime }
    private fun LogRing.text() = lines.value.map { "${it.tag}: ${it.message}" }

    private fun TestScope.watch(ring: LogRing) = DiagnosticsWatch(ring, Aliases()) { currentTime }.also {
        it.follow(backgroundScope, connection, flowOf(SessionState.SignedOut()), players.map { it.first() }, players, queues)
        runCurrent()
    }

    @Test
    fun theConnectionIsRemembered() = runTest {
        val ring = ring()
        val watch = watch(ring)
        connection.value = ConnectionState.Connected(server, 1, "https://music.example.com"); runCurrent()
        assertEquals(ConnectionHistory(connectedAt = 0, connections = 1), watch.connection)
        watch.failed(ConnectionFailure(ConnectionTrouble.DROPPED, error = "SocketException"), errand = false)
        connection.value = ConnectionState.Connecting(1); runCurrent()
        assertEquals(1, watch.connection.drops)
        watch.failed(ConnectionFailure(ConnectionTrouble.REFUSED), errand = false)
        watch.failed(ConnectionFailure(ConnectionTrouble.TLS), errand = true)
        assertEquals(ConnectionHistory(null, 1, 1, ConnectionFailure(ConnectionTrouble.REFUSED), 0), watch.connection)
        assertEquals(
            listOf("connected, server 2.11.1, schema 140", "failed, DROPPED, SocketException", "connecting, attempt 2", "failed, REFUSED", "a second connection failed, TLS"),
            ring.lines.value.filter { it.tag == "Connection" }.drop(1).map { it.message },
        )
    }

    @Test
    fun whatPlaysIsToldWithoutNamesAndTimed() = runTest {
        val ring = ring()
        val watch = watch(ring)
        watch.calling("players/cmd/play", null)
        advanceTimeBy(1_500)
        watch.called("players/cmd/play", CallOutcome.Answered, 700.milliseconds)
        players.value = listOf(den.copy(playbackState = PlaybackState.PLAYING)); runCurrent()
        assertEquals(1_500.milliseconds, watch.lastStart?.heardAfter)
        assertEquals(
            listOf("Command: players/cmd/play sent, the queue as it was", "Command: players/cmd/play answered after 700 ms", "Playing: heard 1500 ms after it was asked for", "Playing: speaker#1, playing, item#1"),
            ring.text().filterNot { it.startsWith("Start:") }.takeLast(4),
        )
        assertTrue(ring.text().none { "Den" in it || "Harbour" in it })
    }

    @Test
    fun theStepsOfAStartAreWrittenDownForAMinute() = runTest {
        val ring = ring()
        val watch = watch(ring)
        val item = QueueItem("i1", "ma-den", name = "Harbour Song")
        val waiting = PlayerQueue("ma-den", active = true, itemCount = 1, state = PlaybackState.PLAYING, currentItem = item, startsBy = 20.0)
        watch.calling("player_queues/play_media", null)
        advanceTimeBy(1_100)
        players.value = listOf(den.copy(provider = "heos--Xy12", playbackState = PlaybackState.PLAYING)); runCurrent()
        queues.value = mapOf("ma-den" to waiting); runCurrent()
        queues.value = mapOf("ma-den" to waiting.copy(itemCount = 26)); runCurrent()
        advanceTimeBy(14_400)
        queues.value = mapOf("ma-den" to waiting.copy(itemCount = 26, startsBy = null, state = PlaybackState.IDLE)); runCurrent()
        advanceTimeBy(60_000)
        queues.value = mapOf("ma-den" to waiting.copy(itemCount = 26, startsBy = null, elapsedTime = 12.34)); runCurrent()
        assertEquals(
            listOf(
                "Start: after 1100 ms queue none, heos speaker playing",
                "Start: after 1100 ms queue playing, heos speaker playing, no position told yet, item#1, 1 in the queue",
                "Start: after 1100 ms queue playing, heos speaker playing, no position told yet, item#1, 26 in the queue",
                "Start: after 15500 ms queue idle, heos speaker playing, told at 0.0 s, item#1, 26 in the queue",
            ),
            ring.text().filter { it.startsWith("Start:") },
        )
    }

    @Test
    fun aStartWithoutAPositionIsOnlyTakenAsHeard() = runTest {
        val ring = ring()
        val watch = watch(ring)
        watch.calling("player_queues/play_media", null)
        val item = QueueItem("i1", "ma-den", name = "Harbour Song")
        queues.value = mapOf("ma-den" to PlayerQueue("ma-den", state = PlaybackState.PLAYING, currentItem = item, startsBy = 20.0, gaveUpWaiting = true)); runCurrent()
        assertTrue("Playing: no position told, taken as heard 0 ms after it was asked for" in ring.text())
        assertFalse(watch.lastStart!!.positionTold)
    }

    @Test
    fun aCheckedAddressIsRememberedAndNeverLogged() = runTest {
        val ring = ring()
        val watch = DiagnosticsWatch(ring, Aliases()) { 7 }
        assertEquals(server, watch.checking("https://music.example.com") { server })
        assertEquals(AddressCheck("https://music.example.com", 7, server, null), watch.lastCheck)
        watch.checking("https://nas.example.com") { failed -> null.also { failed(ConnectionFailure(ConnectionTrouble.NOT_THE_SERVER, 302)) } }
        assertFailsWith<ClientCertificateRequiredException> { watch.checking("https://nas.example.com") { throw ClientCertificateRequiredException() } }
        assertEquals(
            listOf("Address: a server answered, 2.11.1, schema 140", "Address: failed, NOT_THE_SERVER, HTTP 302", "Address: failed, CERTIFICATE_WANTED"),
            ring.text(),
        )
    }

    @Test
    fun aSignInIsToldByItsSteps() {
        val ring = LogRing { 0 }
        val watch = DiagnosticsWatch(ring, Aliases()) { 0 }
        watch.begun(SignInMethod.PASSWORD, "music.example.com")
        watch.calling("auth/login", buildJsonObject { put("username", "wren"); put("password", "feather") })
        watch.called("auth/login", CallOutcome.Answered, 30.milliseconds)
        watch.ended(SignInResult.Failed(SignInError.WRONG_CREDENTIALS))
        assertEquals("https://music.example.com", watch.lastSignIn?.baseUrl)
        assertEquals(listOf("SignIn: begun, PASSWORD", "Command: auth/login answered after 30 ms", "SignIn: failed, at the login, WRONG_CREDENTIALS"), ring.text())
    }

    @Test
    fun readsAreKeptOnlyWhenTheyFailOrTakeLong() {
        val kept = { command: String, outcome: CallOutcome, ms: Int -> isTelling(command, outcome, ms.milliseconds) }
        assertEquals(
            listOf(false, true, true, true, false, false, false, true),
            listOf(
                kept("music/albums/get", CallOutcome.Answered, 40), kept("music/albums/get", CallOutcome.Answered, 1_200), kept("music/albums/get", CallOutcome.Refused(1), 40),
                kept("players/cmd/pause", CallOutcome.Answered, 40), kept("time", CallOutcome.Answered, 4), kept("players/cmd/play", CallOutcome.GivenUp, 40),
                kept("auth/me", CallOutcome.Answered, 40), kept("auth/login", CallOutcome.Answered, 40),
            ),
        )
    }

    @Test
    fun theClientTellsOfItsCallsWithoutTheirArguments() = runTest {
        val fake = FakeMaServer()
        fake.on("players/cmd/pause") { Reply.Fail(5, "Zoë's Den is off") }
        val ring = ring()
        val client = MaClient(fake, backgroundScope, watcher = DiagnosticsWatch(ring, Aliases()) { currentTime })
        client.connect(checkNotNull(ServerAddress.parse("https://music.example.com")))
        client.state.first { it is ConnectionState.Connected }
        assertFailsWith<MaException> { client.call("players/cmd/pause") }
        assertTrue(ring.text().single().startsWith("Command: players/cmd/pause refused with error 5 after "))
    }

    @Test
    fun aRefusalIsToldWithItsReason() = runTest {
        val fake = FakeMaServer()
        fake.on("player_queues/play_media") { Reply.Fail(999, "Server returned HTTP 401: Unauthorized.\nZoë is signed out") }
        val ring = ring()
        val watch = DiagnosticsWatch(ring, Aliases()) { currentTime }
        val client = MaClient(fake, backgroundScope, watcher = watch)
        client.connect(checkNotNull(ServerAddress.parse("https://music.example.com")))
        client.state.first { it is ConnectionState.Connected }
        assertFailsWith<MaException> { client.call("player_queues/play_media") }
        val told = "refused with error 999 (Server returned HTTP 401: Unauthorized)"
        assertTrue(ring.text().last().startsWith("Command: player_queues/play_media $told after "))
        assertEquals(told, watch.lastStart?.outcome?.let(::textOf))
    }
}
