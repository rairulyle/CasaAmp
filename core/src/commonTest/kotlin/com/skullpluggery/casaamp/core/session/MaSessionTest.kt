package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val URL = "https://music.example.com"
private val HOME = ServerInfo("srv", "2.10.16", 65, "Home")

private fun FakeMaServer.acceptLogin() {
    on("auth/login") {
        Reply.Ok(
            buildJsonObject {
                put("success", true)
                put("access_token", "tok-1")
                putJsonObject("user") { put("username", "dev") }
            }
        )
    }
    on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionTest {
    private val server = FakeMaServer()
    private val settings = MapSettings()
    private val store = SettingsSessionStore(settings)

    private fun TestScope.newSession(client: MaClient = MaClient(server, backgroundScope)) =
        MaSession(client, store, "CasaAmp test", backgroundScope)

    @Test fun startsSignedOutWithNothingStored() = runTest {
        val session = newSession()
        session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test fun signInStoresTokenAndBecomesReady() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start()
        assertEquals(SignInResult.Success, session.signIn(" music.example.com/ ", "dev", "s3cret"))
        assertEquals(StoredSession(URL, "dev", "tok-1"), store.load())
        val ready = session.state.value as SessionState.Ready
        assertEquals("dev" to 1, ready.username to ready.seq)
        val login = server.received.first { it["command"]!!.jsonPrimitive.content == "auth/login" }["args"]!!.jsonObject
        assertEquals("CasaAmp test", login["device_name"]!!.jsonPrimitive.content)
        assertFalse(settings.keys.any { settings.getStringOrNull(it) == "s3cret" })
    }

    @Test fun wrongPasswordStoresNothing() = runTest {
        val session = newSession()
        server.on("auth/login") { Reply.Ok(buildJsonObject { put("success", false); put("error", "Invalid") }) }
        session.start()
        assertEquals(SignInResult.Failed(SignInError.WRONG_CREDENTIALS), session.signIn(URL, "dev", "nope"))
        assertNull(store.load())
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test fun badAddressNeverConnects() = runTest {
        val session = newSession()
        session.start()
        assertEquals(SignInResult.Failed(SignInError.INVALID_ADDRESS), session.signIn("ftp://x", "dev", "pw"))
        assertEquals(0, server.openCount)
    }

    @Test fun unreachableServerFailsAfter10Seconds() = runTest {
        val session = newSession()
        server.refuse = true; session.start()
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.signIn(URL, "dev", "pw"))
        assertEquals(10_000, currentTime)
        advanceTimeBy(60_000); assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test fun oldServerIsRefused() = runTest {
        val session = newSession()
        server.helloJson = """{"server_id":"srv","server_version":"2.9.0","schema_version":44}"""
        session.start()
        assertEquals(SignInResult.Failed(SignInError.SERVER_TOO_OLD), session.signIn(URL, "dev", "pw"))
    }

    @Test fun unparseableServerVersionIsRefusedAndDisconnects() = runTest {
        val session = newSession()
        server.helloJson = """{"server_id":"srv","server_version":"99999999999.0.0","schema_version":65}"""
        session.start()
        assertEquals(SignInResult.Failed(SignInError.SERVER_TOO_OLD), session.signIn(URL, "dev", "pw"))
        runCurrent()
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertEquals(0, server.openSocketCount)
        assertNull(store.load())
    }

    @Test fun serverSupportTable() {
        fun ok(version: String, schema: Int) = isServerSupported(ServerInfo("s", version, schema))
        assertTrue(ok("2.10.16", 65)); assertTrue(ok("2.10.7", 45)); assertTrue(ok("2.11.0b3", 87)); assertTrue(ok("3.0.0.dev0", 140))
        assertFalse(ok("2.10.6", 65)); assertFalse(ok("2.10.16", 44)); assertFalse(ok("garbage", 65)); assertFalse(ok("99999999999.0.0", 65))
    }

    @Test fun secondSignInWhileRunningIsBusy() = runTest {   // Review Focus 5
        val session = newSession()
        server.on("auth/login") { Reply.Silent }; session.start()
        val first = async { session.signIn(URL, "dev", "pw") }; runCurrent()
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signIn(URL, "dev", "pw"))
        first.cancel()
        assertEquals(1, server.received.count { it["command"]!!.jsonPrimitive.content == "auth/login" })
    }

    @Test fun signInWhileSignedInIsBusy() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        val opens = server.openCount
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signIn("https://other.example.com", "dev", "pw"))
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(StoredSession(URL, "dev", "tok-1"), store.load())
        assertEquals(opens, server.openCount)
        assertEquals(1, server.received.count { it["command"]!!.jsonPrimitive.content == "auth/login" })
    }

    @Test fun signInWhileReconnectingIsBusy() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1"))
        server.refuse = true; session.start(); runCurrent()
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signIn(URL, "dev", "pw"))
        assertEquals(StoredSession(URL, "dev", "tok-1"), store.load())
    }

    @Test fun resumesStoredToken() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals("tok-1", server.received.single()["args"]!!.jsonObject["token"]!!.jsonPrimitive.content)
    }

    @Test fun rejectedTokenSignsOutAndKeepsPrefill() = runTest {   // Review Focus 3
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-old")); server.on("auth") { Reply.Fail(23, "Invalid or expired token") }
        session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null), store.load())
        advanceTimeBy(60_000); assertEquals(1, server.openCount)
    }

    @Test fun unreachableAtStartKeepsSessionAndRetries() = runTest {   // Review Focus 4
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        server.refuse = true; session.start(); advanceTimeBy(60_000)
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        assertEquals("tok-1", store.load()!!.token)
        server.refuse = false; advanceTimeBy(15_001)
        assertIs<SessionState.Ready>(session.state.value)
    }

    @Test fun reconnectReauthenticatesWithNewSeq() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        server.drop(); runCurrent()
        assertEquals(SessionState.Connecting(URL, "dev", HOME), session.state.value)
        advanceTimeBy(1_001)
        assertEquals(2, (session.state.value as SessionState.Ready).seq)
        assertEquals(2, server.received.count { it["command"]!!.jsonPrimitive.content == "auth" })
    }

    @Test fun signOutClearsTokenAndDisconnects() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth/logout") { Reply.Ok(null) }; session.start(); session.signIn(URL, "dev", "pw")
        session.signOut()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null), store.load())
        advanceTimeBy(60_000); assertEquals(1, server.openCount)
    }

    @Test fun accessTokenFollowsSignInAndSignOut() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth/logout") { Reply.Ok(null) }; session.start()
        assertNull(session.accessToken())
        session.signIn(URL, "dev", "pw")
        assertEquals("tok-1", session.accessToken())
        assertFalse(session.state.value.toString().contains("tok-1"))
        session.signOut()
        assertNull(session.accessToken())

        store.save(StoredSession(URL, "dev", "tok-2"))
        val resumed = newSession()
        resumed.start(); runCurrent()
        assertEquals("tok-2", resumed.accessToken())
    }

    @Test fun startWithoutTokenOffersPrefill() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", null)); session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun authTimeoutRetriesOnTheSameConnection() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1"))
        var calls = 0
        server.on("auth") { if (calls++ == 0) Reply.Silent else Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); advanceTimeBy(30_000)
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        advanceTimeBy(1_001)
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(1, server.openCount)
        assertEquals("tok-1", store.load()!!.token)
    }

    @Test fun unexpectedAuthErrorRetriesWithBackoff() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1"))
        var calls = 0
        server.on("auth") { if (calls++ < 2) Reply.Fail(999, "boom") else Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        advanceTimeBy(1_000 + 2_000 + 1)
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(3, calls)
        assertEquals(1, server.openCount)
    }

    @Test fun signInReturnsSuccessWhenAuthStallsAfterLogin() = runTest {
        val session = newSession()
        server.on("auth/login") { Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-1") }) }
        server.on("auth") { Reply.Silent }
        session.start()
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw"))
        assertEquals(10_000, currentTime)
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        assertEquals(StoredSession(URL, "dev", "tok-1"), store.load())
    }

    @Test fun connectingDuringSignInCarriesTheUsernameBeingSignedIn() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "earlier", null))
        server.on("auth/login") { Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-1") }) }
        server.on("auth") { Reply.Silent }
        session.start()
        session.signIn(URL, "listener", "pw")
        assertEquals(SessionState.Connecting(URL, "listener"), session.state.value)
    }

    @Test fun droppedConnectionCancelsAuthRetry() = runTest {
        val session = newSession()
        store.save(StoredSession(URL, "dev", "tok-1"))
        var calls = 0
        server.on("auth") { if (calls++ == 0) Reply.Fail(999, "boom") else Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        server.drop(); advanceTimeBy(1_001)
        assertEquals(2, (session.state.value as SessionState.Ready).seq)
        assertEquals(2, calls)
    }

    @Test fun connectingKeepsLastServerAfterDrop() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        server.drop(); runCurrent()
        assertEquals(SessionState.Connecting(URL, "dev", HOME), session.state.value)
    }

    @Test fun readyCarriesBaseUrl() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn(" music.example.com/ ", "dev", "pw")
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
    }

    @Test fun loginServerErrorIsFailedNotWrongCredentials() = runTest {
        val session = newSession()
        server.on("auth/login") { Reply.Fail(999, null) }
        session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signIn(URL, "dev", "pw"))
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(store.load())
    }

    @Test fun loginSuccessFalseIsWrongCredentials() = runTest {
        val session = newSession()
        server.on("auth/login") { Reply.Ok(buildJsonObject { put("success", false); put("error", "x") }) }
        session.start()
        assertEquals(SignInResult.Failed(SignInError.WRONG_CREDENTIALS), session.signIn(URL, "dev", "pw"))
    }

    @Test fun tokenRejectedRightAfterLoginIsFailed() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth") { Reply.Fail(23, "Invalid or expired token") }
        session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signIn(URL, "dev", "pw"))
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun signOutReturnsWhenServerIsSilent() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth/logout") { Reply.Silent }; session.start(); session.signIn(URL, "dev", "pw")
        val before = currentTime
        session.signOut()
        assertEquals(5_000, currentTime - before)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null), store.load())
    }

    @Test fun signInCancelledByCallerLeavesSignedOutAndFree() = runTest {
        val client = MaClient(server, backgroundScope)
        val session = newSession(client)
        server.on("auth/login") { Reply.Silent }; session.start()
        val first = async { session.signIn(URL, "dev", "pw") }; runCurrent()
        first.cancel(); runCurrent()
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertEquals(ConnectionState.Disconnected, client.state.value)
        server.acceptLogin()
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw"))
    }

    @Test fun signOutWhileAuthInFlightEndsSignedOut() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth") { Reply.Silent }; session.start()
        val signIn = async { session.signIn(URL, "dev", "pw") }; runCurrent()
        session.signOut()
        assertEquals(SignInResult.Failed(SignInError.FAILED), signIn.await())
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null), store.load())
        val opens = server.openCount
        advanceTimeBy(60_000)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(opens, server.openCount)
    }

    @Test fun reconnectDuringLoginIsUnreachable() = runTest {
        val session = newSession()
        server.on("auth/login") { Reply.Silent }; session.start()
        val signIn = async { session.signIn(URL, "dev", "pw") }; runCurrent()
        server.drop(); runCurrent()
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), signIn.await())
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(store.load())
    }

    @Test fun baseUrlOfEachState() {
        val server = ServerInfo(serverId = "s", serverVersion = "2.10.16", schemaVersion = 65)
        val states: List<SessionState> = listOf(
            SessionState.Ready(server, "dev", 1, "https://a.example.com"),
            SessionState.Connecting("https://b.example.com", "dev"),
            SessionState.SignedOut(Prefill("https://c.example.com", "dev")),
        )
        assertEquals(listOf("https://a.example.com", "https://b.example.com", ""), states.map { it.baseUrl })
    }

    @Test fun newConnectionsSkipTheCurrentOne() = runTest {
        val server = ServerInfo(serverId = "s", serverVersion = "2.10.16", schemaVersion = 65)
        fun ready(seq: Int) = SessionState.Ready(server, "dev", seq, "https://music.example.com")
        val state = MutableStateFlow<SessionState>(ready(1))
        val seen = mutableListOf<Int>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.newConnections().collect { seen += it } }
        state.value = SessionState.Connecting("https://music.example.com", "dev", server)
        state.value = ready(2)
        state.value = ready(2)
        state.value = ready(3)
        assertEquals(listOf(2, 3), seen)
    }

    @Test fun newConnectionsIncludeTheFirstWhenStartedWhileConnecting() = runTest {
        val server = ServerInfo(serverId = "s", serverVersion = "2.10.16", schemaVersion = 65)
        val state = MutableStateFlow<SessionState>(SessionState.Connecting("https://music.example.com", "dev"))
        val seen = mutableListOf<Int>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.newConnections().collect { seen += it } }
        state.value = SessionState.Ready(server, "dev", 1, "https://music.example.com")
        assertEquals(listOf(1), seen)
    }
}
