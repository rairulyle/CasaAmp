package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.server.ServerAddress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val URL = "https://music.example.com"
private const val URL_WS = "wss://music.example.com/ws"
private const val OTHER = "https://other.example.com"
private const val OTHER_WS = "wss://other.example.com/ws"
private const val PLAIN = "http://192.0.2.20:8095"
private const val PLAIN_WS = "ws://192.0.2.20:8095/ws"
private val HOME = ServerInfo("srv", "2.10.16", 65, "Home")
private const val HANDED_TOKEN = "eyJhbGciOiJIUzI1NiJ9.handed-over.signature"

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

    private fun stored() = store.load().active

    private fun keep(vararg sessions: StoredSession) = store.save(StoredAccounts(sessions.toList(), sessions.first().id))

    private fun TestScope.newSession(client: MaClient = MaClient(server, backgroundScope)) =
        MaSession(client, store, "CasaAmp test", backgroundScope)

    private suspend fun TestScope.signedInSession(): MaSession {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        return session
    }

    private fun TestScope.recordStates(session: MaSession): List<SessionState> {
        val states = mutableListOf<SessionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.state.collect { states += it } }
        return states
    }

    private fun authsAt(url: String) = server.receivedAt.filter { (at, frame) ->
        at == url && frame["command"]!!.jsonPrimitive.content == "auth"
    }.map { it.second["args"]!!.jsonObject }

    @Test fun startsSignedOutWithNothingStored() = runTest {
        val session = newSession()
        session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test fun signInStoresTokenAndBecomesReady() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start()
        assertEquals(SignInResult.Success, session.signIn(" music.example.com/ ", "dev", "s3cret"))
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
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
        assertNull(stored())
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
        assertNull(stored())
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
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        assertEquals(opens, server.openCount)
        assertEquals(1, server.received.count { it["command"]!!.jsonPrimitive.content == "auth/login" })
    }

    @Test fun signInWhileReconnectingIsBusy() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1"))
        server.refuse = true; session.start(); runCurrent()
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signIn(URL, "dev", "pw"))
        assertEquals(StoredSession(URL, "dev", "tok-1"), stored())
    }

    @Test fun resumesStoredToken() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals("tok-1", server.received.single()["args"]!!.jsonObject["token"]!!.jsonPrimitive.content)
    }

    @Test fun rejectedTokenSignsOutAndKeepsPrefill() = runTest {   // Review Focus 3
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-old")); server.on("auth") { Reply.Fail(23, "Invalid or expired token") }
        session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null), stored())
        advanceTimeBy(60_000); assertEquals(1, server.openCount)
    }

    @Test fun unreachableAtStartKeepsSessionAndRetries() = runTest {   // Review Focus 4
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        server.refuse = true; session.start(); advanceTimeBy(60_000)
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        assertEquals("tok-1", stored()!!.token)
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

    @Test fun signOutRemovesTheAccountAndDisconnects() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth/logout") { Reply.Ok(null) }; session.start(); session.signIn(URL, "dev", "pw")
        session.signOut()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredAccounts(removed = Prefill(URL, "dev")), store.load())
        advanceTimeBy(60_000); assertEquals(1, server.openCount)
    }

    @Test fun signingInRightAfterASignOutWorks() = runTest {
        val session = signedInSession(); runCurrent()
        server.on("auth/logout") { Reply.Ok(null) }
        session.signOut()
        assertEquals(SignInResult.Success, session.signIn(OTHER, "dev", "pw"))
        assertEquals(OTHER, assertIs<SessionState.Ready>(session.state.value).baseUrl)
        advanceTimeBy(60_000)
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(1, server.openSocketCount)
    }

    @Test fun accessTokenFollowsSignInAndSignOut() = runTest {
        val session = newSession()
        server.acceptLogin(); server.on("auth/logout") { Reply.Ok(null) }; session.start()
        assertNull(session.accessToken(URL))
        session.signIn(URL, "dev", "pw")
        assertEquals("tok-1", session.accessToken(URL))
        assertFalse(session.state.value.toString().contains("tok-1"))
        session.signOut()
        assertNull(session.accessToken(URL))

        keep(StoredSession(URL, "dev", "tok-2"))
        val resumed = newSession()
        resumed.start(); runCurrent()
        assertEquals("tok-2", resumed.accessToken(URL))
    }

    @Test fun startWithoutTokenOffersPrefill() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", null)); session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun authTimeoutRetriesOnTheSameConnection() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1"))
        var calls = 0
        server.on("auth") { if (calls++ == 0) Reply.Silent else Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); advanceTimeBy(30_000)
        assertEquals(SessionState.Connecting(URL, "dev"), session.state.value)
        advanceTimeBy(1_001)
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(1, server.openCount)
        assertEquals("tok-1", stored()!!.token)
    }

    @Test fun unexpectedAuthErrorRetriesWithBackoff() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1"))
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
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun connectingDuringSignInCarriesTheUsernameBeingSignedIn() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "earlier", null))
        server.on("auth/login") { Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-1") }) }
        server.on("auth") { Reply.Silent }
        session.start()
        session.signIn(URL, "listener", "pw")
        assertEquals(SessionState.Connecting(URL, "listener"), session.state.value)
    }

    @Test fun droppedConnectionCancelsAuthRetry() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1"))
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
        assertNull(stored())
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
        assertEquals(StoredAccounts(removed = Prefill(URL, "dev")), store.load())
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
        assertEquals(StoredAccounts(removed = Prefill(URL, "dev")), store.load())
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
        assertNull(stored())
    }

    @Test fun changeAddressSwitchesAfterVerifying() = runTest {
        val session = signedInSession()
        val before = session.state.value as SessionState.Ready
        assertEquals(ChangeAddressResult.Success, session.changeAddress("other.example.com"))
        assertEquals(OTHER_WS, server.openedUrls.last())
        assertEquals(listOf("tok-1", "tok-1"), authsAt(OTHER_WS).map { it["token"]!!.jsonPrimitive.content })
        assertEquals(StoredSession(OTHER, "dev", "tok-1", "srv"), stored())
        assertEquals(1, server.openSocketCount)
        val ready = session.state.value as SessionState.Ready
        assertEquals(OTHER, ready.baseUrl)
        assertTrue(ready.seq > before.seq)
        assertEquals("tok-1", session.accessToken(OTHER))
        advanceTimeBy(60_000)
        assertEquals(ready, session.state.value)
        assertEquals(2, authsAt(OTHER_WS).size)
    }

    @Test fun changeAddressToADifferentServerNeverSendsTheToken() = runTest {
        val session = signedInSession()
        server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.DIFFERENT_SERVER), session.changeAddress(OTHER))
        assertTrue(authsAt(OTHER_WS).isEmpty())
        runCurrent()
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun changeAddressFromHttpsToHttpWithoutConsentNeverConnects() = runTest {
        val session = signedInSession()
        val opens = server.openCount
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_ENCRYPTED), session.changeAddress(PLAIN))
        runCurrent()
        assertEquals(opens, server.openCount)
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun changeAddressFromHttpsToHttpWithConsentMovesTheSession() = runTest {
        val session = signedInSession()
        assertEquals(ChangeAddressResult.Success, session.changeAddress(PLAIN, acceptUnencrypted = true))
        assertEquals(PLAIN, assertIs<SessionState.Ready>(session.state.value).baseUrl)
        assertEquals(listOf("tok-1", "tok-1"), authsAt(PLAIN_WS).map { it["token"]!!.jsonPrimitive.content })
        assertEquals(StoredSession(PLAIN, "dev", "tok-1", "srv"), stored())
    }

    @Test fun consentToAnUnencryptedAddressNeverSendsTheTokenToADifferentServer() = runTest {
        val session = signedInSession()
        server.helloAt[PLAIN_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.DIFFERENT_SERVER), session.changeAddress(PLAIN, acceptUnencrypted = true))
        assertTrue(PLAIN_WS in server.openedUrls)
        assertTrue(authsAt(PLAIN_WS).isEmpty())
        runCurrent()
        assertEquals(URL, assertIs<SessionState.Ready>(session.state.value).baseUrl)
    }

    @Test fun changeAddressFromHttpMayGoToHttpOrHttps() = runTest {
        val session = newSession()
        server.acceptLogin(); session.start(); session.signIn("http://192.0.2.10:8095", "dev", "pw")
        assertEquals(ChangeAddressResult.Success, session.changeAddress(PLAIN))
        assertEquals(ChangeAddressResult.Success, session.changeAddress(URL))
    }

    @Test fun changeAddressToAServerWithABlankIdNeverSendsTheToken() = runTest {
        val session = signedInSession()
        server.helloAt[OTHER_WS] = """{"server_id":"","server_version":"2.10.16","schema_version":65}"""
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.DIFFERENT_SERVER), session.changeAddress(OTHER))
        assertTrue(authsAt(OTHER_WS).isEmpty())
        runCurrent()
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
    }

    @Test fun changeAddressToAServerWithNoIdNeverSendsTheToken() = runTest {
        val session = signedInSession()
        server.helloAt[OTHER_WS] = """{"server_version":"2.10.16","schema_version":65}"""
        assertIs<ChangeAddressResult.Failed>(session.changeAddress(OTHER))
        assertTrue(authsAt(OTHER_WS).isEmpty())
        runCurrent()
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun changeAddressChecksAgainstTheStoredServerWhenTheOldOneIsGone() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1", "srv")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        server.refusedUrls += URL_WS
        session.start(); runCurrent()
        assertEquals(ChangeAddressResult.Success, session.changeAddress(OTHER))
        assertEquals(listOf("tok-1", "tok-1"), authsAt(OTHER_WS).map { it["token"]!!.jsonPrimitive.content })
        assertEquals(StoredSession(OTHER, "dev", "tok-1", "srv"), stored())
    }

    @Test fun changeAddressWithNoKnownIdentityNeverSendsTheToken() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1")); server.refusedUrls += URL_WS
        session.start(); runCurrent()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.DIFFERENT_SERVER), session.changeAddress(OTHER))
        assertTrue(authsAt(OTHER_WS).isEmpty())
    }

    @Test fun signInStoresTheServerIdentity() = runTest {
        signedInSession()
        assertEquals("srv", stored()?.serverId)
    }

    @Test fun aStoredSessionWithoutIdentityLearnsItOnItsFirstAuth() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun aReconnectToADifferentServerAtTheSameAddressNeverSendsTheToken() = runTest {
        val session = newSession()
        keep(StoredSession(URL, "dev", "tok-1", "srv")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        server.helloAt[URL_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        session.start(); runCurrent()
        assertTrue(authsAt(URL_WS).isEmpty())
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredSession(URL, "dev", null, "srv"), stored())
    }

    @Test fun changeAddressToSameAddressDoesNothing() = runTest {
        val session = signedInSession()
        val before = session.state.value
        val opens = server.openCount
        assertEquals(ChangeAddressResult.Success, session.changeAddress(" music.example.com/ "))
        runCurrent()
        assertEquals(before, session.state.value)
        assertEquals(opens, server.openCount)
    }

    @Test fun changeAddressInvalid() = runTest {
        val session = signedInSession()
        val opens = server.openCount
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.INVALID_ADDRESS), session.changeAddress("ftp://x"))
        assertEquals(opens, server.openCount)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
    }

    @Test fun changeAddressUnreachableStaysOnOldServer() = runTest {
        val session = signedInSession()
        server.refusedUrls += OTHER_WS
        val start = currentTime
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.UNREACHABLE), session.changeAddress(OTHER))
        assertEquals(10_000, currentTime - start)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        runCurrent()
        val ready = session.state.value as SessionState.Ready
        assertEquals(URL to 1, ready.baseUrl to ready.seq)
        assertEquals(1, server.openSocketCount)
        assertTrue(authsAt(OTHER_WS).isEmpty())
    }

    @Test fun changeAddressToAnOldServerStaysOnOldServer() = runTest {
        val session = signedInSession()
        server.helloAt[OTHER_WS] = """{"server_id":"srv","server_version":"2.9.0","schema_version":44}"""
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.SERVER_TOO_OLD), session.changeAddress(OTHER))
        runCurrent()
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        assertTrue(authsAt(OTHER_WS).isEmpty())
    }

    @Test fun changeAddressRejectedTokenStaysOnOldServer() = runTest {
        val session = signedInSession()
        server.onAt(OTHER_WS, "auth") { Reply.Fail(23, "Invalid or expired token") }
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_ACCEPTED), session.changeAddress(OTHER))
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        runCurrent()
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals("tok-1", session.accessToken(URL))
    }

    @Test fun changeAddressWhenSignedOut() = runTest {
        val session = newSession()
        session.start()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_SIGNED_IN), session.changeAddress(OTHER))
        assertEquals(0, server.openCount)
    }

    @Test fun tokenIsNeverSentToAnAddressTheSessionDoesNotOwn() = runTest {
        val client = MaClient(server, backgroundScope)
        val session = newSession(client)
        keep(StoredSession(URL, "dev", "tok-1")); server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.start(); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        client.connect(ServerAddress.parse(OTHER)!!)
        advanceTimeBy(60_000)
        assertIs<ConnectionState.Connected>(client.state.value)
        assertEquals(OTHER_WS, server.openedUrls.last())
        assertTrue(authsAt(OTHER_WS).isEmpty())
        assertEquals(1, authsAt(URL_WS).size)
    }

    @Test fun changeAddressKeepsShowingTheOldServerWhileChecking() = runTest {
        val session = signedInSession()
        val before = session.state.value
        val states = recordStates(session)
        server.onAt(OTHER_WS, "auth") { Reply.Silent }
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        assertEquals(1, authsAt(OTHER_WS).size)
        advanceTimeBy(9_000)
        assertEquals(listOf(before), states)
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.UNREACHABLE), change.await())
        runCurrent()
        assertEquals(listOf(before), states)
    }

    @Test fun commandsGoToTheOldServerWhileANewAddressIsChecked() = runTest {
        val client = MaClient(server, backgroundScope)
        val session = newSession(client)
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        server.on("players/cmd/pause") { Reply.Ok(null) }
        server.onAt(OTHER_WS, "auth") { Reply.Silent }
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        client.call("players/cmd/pause")
        assertEquals(listOf(URL_WS), server.receivedAt.filter { it.second["command"]!!.jsonPrimitive.content == "players/cmd/pause" }.map { it.first })
        change.cancel()
    }

    @Test fun changeAddressCancelledByItsCallerStaysOnTheOldServer() = runTest {
        val session = signedInSession()
        server.onAt(OTHER_WS, "auth") { Reply.Silent }
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        change.cancel(); runCurrent()
        assertEquals(1, server.openSocketCount)
        assertEquals(URL, (session.state.value as SessionState.Ready).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        server.onAt(OTHER_WS, "auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        assertEquals(ChangeAddressResult.Success, session.changeAddress(OTHER))
    }

    @Test fun changeAddressWhileASignOutRunsIsRefused() = runTest {
        val session = signedInSession()
        server.on("auth/logout") { Reply.Silent }
        val signOut = async { session.signOut() }
        runCurrent()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.BUSY), session.changeAddress(OTHER))
        assertFalse(OTHER_WS in server.openedUrls)
        signOut.await()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun changeAddressCancelledWhileWaitingToConnectStaysOnTheOldServer() = runTest {
        val session = signedInSession()
        server.refusedUrls += OTHER_WS
        val change = async { session.changeAddress(OTHER) }
        runCurrent(); advanceTimeBy(3_000)
        assertEquals(OTHER_WS, server.openedUrls.last())
        change.cancel(); runCurrent()
        val ready = session.state.value as SessionState.Ready
        assertEquals(URL to 1, ready.baseUrl to ready.seq)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        val opens = server.openCount
        advanceTimeBy(60_000)
        assertEquals(opens, server.openCount)
    }

    @Test fun signOutDuringAnAddressChangeLogsOutOnTheOldServer() = runTest {
        val session = signedInSession()
        server.on("auth/logout") { Reply.Ok(null) }
        server.onAt(OTHER_WS, "auth") { Reply.Silent }
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        session.signOut()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_SIGNED_IN), change.await())
        val logouts = server.receivedAt.filter { it.second["command"]!!.jsonPrimitive.content == "auth/logout" }
        assertEquals(listOf(URL_WS), logouts.map { it.first })
        val oldFrames = server.receivedAt.filter { it.first == URL_WS }.map { it.second["command"]!!.jsonPrimitive.content }
        assertEquals(listOf("auth/login", "auth", "auth/logout"), oldFrames)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredAccounts(removed = Prefill(URL, "dev")), store.load())
        val opens = server.openCount
        advanceTimeBy(60_000)
        assertEquals(opens, server.openCount)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun noAuthReachesTheNewAddressAfterASignOut() = runTest {
        val session = signedInSession()
        server.on("auth/logout") { Reply.Ok(null) }
        server.refusedUrls += OTHER_WS
        val change = async { session.changeAddress(OTHER) }
        runCurrent(); advanceTimeBy(2_000)
        session.signOut()
        val opensAfterSignOut = server.openedUrls.size
        server.refusedUrls.clear()
        advanceTimeBy(60_000)
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_SIGNED_IN), change.await())
        assertTrue(server.receivedAt.none { it.first == OTHER_WS }, "frames: ${server.receivedAt}")
        assertFalse(OTHER_WS in server.openedUrls.drop(opensAfterSignOut))
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun signOutDuringAnAddressChangeStillEndsWhenTheOldServerIsGone() = runTest {
        val session = signedInSession()
        server.on("auth/logout") { Reply.Ok(null) }
        server.onAt(OTHER_WS, "auth") { Reply.Silent }
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        server.refusedUrls += URL_WS
        server.dropAt(URL_WS); runCurrent()
        val start = currentTime
        session.signOut()
        assertTrue(currentTime - start <= 5_000, "took ${currentTime - start} ms")
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_SIGNED_IN), change.await())
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(StoredAccounts(removed = Prefill(URL, "dev")), store.load())
        assertTrue(server.receivedAt.none { it.second["command"]!!.jsonPrimitive.content == "auth/logout" })
    }

    @Test fun readyCarriesTheNewAddressOnlyAfterTheTokenWasAccepted() = runTest {
        val session = signedInSession()
        val states = recordStates(session)
        var atAuth: List<SessionState>? = null
        server.onAt(OTHER_WS, "auth") {
            atAuth = atAuth ?: states.toList()
            Reply.Ok(buildJsonObject { put("authenticated", true) })
        }
        assertEquals(ChangeAddressResult.Success, session.changeAddress(OTHER))
        assertEquals(URL, atAuth!!.single().baseUrl)
        assertEquals(OTHER, assertIs<SessionState.Ready>(states.last()).baseUrl)
        assertTrue(states.none { it is SessionState.SignedOut }, "states: $states")
    }

    private fun FakeMaServer.acceptToken(user: String? = "listener") = on("auth") { args ->
        if (args?.get("token")?.jsonPrimitive?.content == HANDED_TOKEN) {
            Reply.Ok(buildJsonObject { put("authenticated", true); user?.let { putJsonObject("user") { put("username", it) } } })
        } else {
            Reply.Fail(23, "Invalid or expired token")
        }
    }

    private fun commands() = server.received.map { it["command"]!!.jsonPrimitive.content }

    @Test fun signInWithTokenSignsInAndStoresTheServersUsername() = runTest {
        val session = newSession()
        server.acceptToken(); session.start()
        assertEquals(SignInResult.Success, session.signInWithToken(" music.example.com/ ", "srv", HANDED_TOKEN))
        assertEquals(StoredSession(URL, "listener", HANDED_TOKEN, "srv"), stored())
        val ready = session.state.value as SessionState.Ready
        assertEquals(Triple("listener", URL, HOME), Triple(ready.username, ready.baseUrl, ready.server))
        assertEquals(listOf("auth"), commands())
        advanceTimeBy(60_000)
        assertEquals(ready, session.state.value)
        assertEquals(listOf("auth"), commands())
    }

    @Test fun signInWithTokenAsksForTheUserWhenTheAuthReplyHasNone() = runTest {
        val session = newSession()
        server.acceptToken(user = null)
        server.on("auth/me") { Reply.Ok(buildJsonObject { put("user_id", "u1"); put("username", "from-me") }) }
        session.start()
        assertEquals(SignInResult.Success, session.signInWithToken(URL, "srv", HANDED_TOKEN))
        assertEquals("from-me", stored()?.username)
        assertEquals(listOf("auth", "auth/me"), commands())
    }

    @Test fun signInWithTokenWithoutAUsernameFromTheServerStoresNothing() = runTest {
        val session = newSession()
        server.acceptToken(user = null)
        server.on("auth/me") { Reply.Ok(buildJsonObject { put("user_id", "u1") }) }
        session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "srv", HANDED_TOKEN))
        assertNull(stored())
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test fun signInWithTokenRejectedStaysSignedOutAndStoresNothing() = runTest {
        val session = newSession()
        server.acceptToken(); session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "srv", "not-the-token"))
        assertNull(stored())
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(session.accessToken(URL))
        runCurrent()
        assertEquals(0, server.openSocketCount)
        val opens = server.openCount
        advanceTimeBy(60_000)
        assertEquals(opens, server.openCount)
    }

    @Test fun signInWithTokenNeverSendsItToAnotherServerThanWasChecked() = runTest {
        val session = newSession()
        server.acceptToken(); session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "checked-before", HANDED_TOKEN))
        assertTrue(authsAt(URL_WS).isEmpty())
        assertNull(stored())
    }

    @Test fun anAuthReplyThatSaysNotAuthenticatedIsARejection() = runTest {
        val session = newSession()
        server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", false); putJsonObject("user") { put("username", "dev") } }) }
        keep(StoredSession(URL, "dev", "tok-1", "srv")); session.start(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "srv", HANDED_TOKEN))
    }

    @Test fun aServerWithoutAnIdGetsNeitherAPasswordNorAToken() = runTest {
        server.helloJson = """{"server_id":"","server_version":"2.10.16","schema_version":65}"""
        server.acceptLogin()
        val session = newSession(); session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signIn(URL, "dev", "pw"))
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "", HANDED_TOKEN)); runCurrent()
        keep(StoredSession(URL, "dev", "tok-1"))
        val restarted = newSession(); restarted.start(); runCurrent()
        assertIs<SessionState.SignedOut>(restarted.state.value)
        assertTrue(server.received.isEmpty(), "frames: ${server.received}")
    }

    @Test fun aHandedTokenThatIsNotUsedIsEndedOnItsServer() = runTest {
        val session = signedInSession(); runCurrent()
        server.acceptToken(); server.on("auth/logout") { Reply.Ok(null) }
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signInWithToken(OTHER, "srv", HANDED_TOKEN)); runCurrent()
        assertEquals(listOf("auth", "auth/logout"), server.receivedAt.filter { it.first == OTHER_WS }.map { it.second["command"]!!.jsonPrimitive.content })
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(1, server.openSocketCount)
    }

    @Test fun anUnusedHandedTokenNeverGoesToAnotherServer() = runTest {
        val session = signedInSession(); runCurrent()
        server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        session.discardToken(OTHER, "srv", HANDED_TOKEN); runCurrent()
        assertTrue(OTHER_WS in server.openedUrls)
        assertTrue(server.receivedAt.none { it.first == OTHER_WS })
    }

    @Test fun commandsWaitForTheServerToBeCheckedOnAReconnect() = runTest {
        val client = MaClient(server, backgroundScope)
        val session = newSession(client)
        server.acceptLogin(); session.start(); session.signIn(URL, "dev", "pw")
        server.on("players/cmd/pause") { Reply.Ok(null) }
        client.call("players/cmd/pause")
        server.on("auth") { Reply.Silent }
        server.drop(); advanceTimeBy(1_001); runCurrent()
        assertIs<ConnectionState.Connected>(client.state.value)
        assertFailsWith<NotConnectedException> { client.call("players/cmd/pause") }
        server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        advanceTimeBy(32_000); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
        client.call("players/cmd/pause")
        assertEquals(2, server.received.count { it["command"]!!.jsonPrimitive.content == "players/cmd/pause" })
    }

    /* The first connection to the new address is the check's, the second the session's own. */
    private fun answerAtOther(second: () -> Unit) {
        var auths = 0
        server.onAt(OTHER_WS, "auth") {
            if (++auths == 1) second()
            Reply.Ok(buildJsonObject { put("authenticated", true) })
        }
    }

    @Test fun aNewAddressTheSessionItselfCannotReachIsGivenUp() = runTest {
        val session = signedInSession()
        answerAtOther { server.refusedUrls += OTHER_WS }
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.UNREACHABLE), session.changeAddress(OTHER)); runCurrent()
        assertEquals(URL, assertIs<SessionState.Ready>(session.state.value).baseUrl)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())
        assertEquals(1, server.openSocketCount)
    }

    @Test fun aNewAddressThatThenLeadsToAnotherServerIsNoSuccess() = runTest {
        val session = signedInSession()
        answerAtOther { server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}""" }
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_ACCEPTED), session.changeAddress(OTHER))
        assertEquals(1, authsAt(OTHER_WS).size)
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test fun signInWithTokenRejectedKeepsAnEarlierPrefill() = runTest {
        val session = newSession()
        keep(StoredSession(OTHER, "earlier", null))
        server.acceptToken(); session.start()
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "srv", "not-the-token"))
        assertEquals(StoredSession(OTHER, "earlier", null), stored())
        assertEquals(SessionState.SignedOut(Prefill(OTHER, "earlier")), session.state.value)
    }

    @Test fun signInWithTokenIsBusyUnlessSignedOut() = runTest {
        val session = signedInSession()
        val opens = server.openCount
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.signInWithToken(OTHER, "srv", HANDED_TOKEN))
        assertEquals(opens, server.openCount)
        assertEquals(StoredSession(URL, "dev", "tok-1", "srv"), stored())

        val other = FakeMaServer().apply { on("auth/login") { Reply.Silent } }
        val signingIn = MaSession(MaClient(other, backgroundScope), SettingsSessionStore(MapSettings()), "CasaAmp test", backgroundScope)
        signingIn.start()
        val first = async { signingIn.signIn(URL, "dev", "pw") }; runCurrent()
        assertEquals(SignInResult.Failed(SignInError.BUSY), signingIn.signInWithToken(URL, "srv", HANDED_TOKEN))
        first.cancel()
    }

    @Test fun signInWithTokenSendsTheTokenOnlyToTheAddressAsked() = runTest {
        val session = newSession()
        keep(StoredSession(OTHER, "earlier", null))
        server.acceptToken(); session.start()
        session.signInWithToken(URL, "srv", HANDED_TOKEN)
        assertEquals(listOf(URL_WS), server.openedUrls)
        assertEquals(listOf(HANDED_TOKEN), authsAt(URL_WS).map { it["token"]!!.jsonPrimitive.content })
        assertTrue(server.receivedAt.none { (at, _) -> at != URL_WS })
    }

    @Test fun signInWithTokenTooOldServer() = runTest {
        val session = newSession()
        server.helloJson = """{"server_id":"srv","server_version":"2.9.0","schema_version":44}"""
        server.acceptToken(); session.start()
        assertEquals(SignInResult.Failed(SignInError.SERVER_TOO_OLD), session.signInWithToken(URL, "srv", HANDED_TOKEN))
        assertTrue(server.received.isEmpty())
        assertNull(stored())
    }

    @Test fun signInWithTokenUnreachable() = runTest {
        val session = newSession()
        server.refuse = true; session.start()
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.signInWithToken(URL, "srv", HANDED_TOKEN))
        assertNull(stored())
    }

    @Test fun signInWithTokenInvalidAddressNeverConnects() = runTest {
        val session = newSession()
        session.start()
        assertEquals(SignInResult.Failed(SignInError.INVALID_ADDRESS), session.signInWithToken("ftp://x", "srv", HANDED_TOKEN))
        assertEquals(0, server.openCount)
    }

    @Test fun signInWithTokenRefusesATokenThatCannotBeOneWithoutConnecting() = runTest {
        val session = newSession()
        session.start()
        listOf("", "   ", "a".repeat(MAX_TOKEN_LENGTH + 1), "tok en", "tok\nen", "tök").forEach { token ->
            assertEquals(SignInResult.Failed(SignInError.FAILED), session.signInWithToken(URL, "srv", token))
        }
        assertEquals(0, server.openCount)
    }

    @Test fun signInWithTokenRecordsTheServerThatAcceptedIt() = runTest {
        val session = newSession()
        server.acceptToken(); session.start()
        session.signInWithToken(URL, "srv", HANDED_TOKEN)
        assertEquals("srv", stored()?.serverId)
        server.helloAt[URL_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        server.drop(); advanceTimeBy(60_000)
        assertEquals(1, authsAt(URL_WS).size)
        assertEquals(SessionState.SignedOut(Prefill(URL, "listener")), session.state.value)
        assertEquals(StoredSession(URL, "listener", null, "srv"), stored())
    }

    @Test fun signInWithTokenThenChangeAddressChecksTheSameServer() = runTest {
        val session = newSession()
        server.acceptToken(); session.start()
        session.signInWithToken(URL, "srv", HANDED_TOKEN)
        server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.DIFFERENT_SERVER), session.changeAddress(OTHER))
        assertTrue(authsAt(OTHER_WS).isEmpty())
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

    @Test
    fun howAndWhenOneSignedInIsKept() = runTest {
        server.acceptLogin()
        val session = MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope, now = { 5 })
        session.start()
        session.signIn(URL, "dev", "pw")
        assertEquals(SignInMark(SignInMethod.PASSWORD, 5), stored()?.signedIn)
        assertEquals(SignInMethod.PASSWORD, session.accounts.value.single().signInMark?.method)
    }

    @Test
    fun aWayToSignInFromANewerVersionIsNotKnown() = assertNull(SignInMark("telepathy", 5).method)

    @Test
    fun everySignInAndSwitchIsToldOfWithHowItEnded() = runTest {
        val told = mutableListOf<Any?>()
        val watcher = object : SignInEvents {
            override fun begun(method: SignInMethod?, addressInput: String) { told += method to addressInput }
            override fun ended(result: SignInResult?) { told += result }
        }
        keep(StoredSession(URL, "dev", "tok-1", "srv"))
        server.acceptLogin()
        val session = MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope, watcher = watcher)
        session.start(autoSignIn = false)
        session.use(session.accounts.value.single().id)
        session.leave()
        session.signIn("not an address", "dev", "pw")
        assertEquals(listOf<Any?>(null to URL, SignInResult.Success, SignInMethod.PASSWORD to "not an address", SignInResult.Failed(SignInError.INVALID_ADDRESS)), told)
    }
}
