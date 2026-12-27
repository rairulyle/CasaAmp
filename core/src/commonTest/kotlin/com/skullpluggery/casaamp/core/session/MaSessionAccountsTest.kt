package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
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
private const val URL_WS = "wss://music.example.com/ws"
private const val OTHER = "https://other.example.com"
private const val OTHER_WS = "wss://other.example.com/ws"

private val dev = StoredSession(URL, "dev", "tok-dev", "srv")
private val guest = StoredSession(URL, "guest", "tok-guest", "srv")
private val away = StoredSession(OTHER, "dev", "tok-away", "srv-2")

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionAccountsTest {
    private val server = FakeMaServer().apply {
        helloAt[OTHER_WS] = """{"server_id":"srv-2","server_version":"2.10.16","schema_version":65,"name":"Away"}"""
        on("auth/login") { args ->
            val username = args!!["username"]!!.jsonPrimitive.content
            Reply.Ok(
                buildJsonObject {
                    put("success", true)
                    put("access_token", "tok-$username")
                    putJsonObject("user") { put("username", username) }
                },
            )
        }
        on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        on("auth/logout") { Reply.Ok(null) }
    }
    private val settings = MapSettings()
    private val store = SettingsSessionStore(settings)

    private fun TestScope.session() = MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope)

    private fun TestScope.started(vararg sessions: StoredSession, autoSignIn: Boolean = true): MaSession {
        store.save(StoredAccounts(sessions.toList(), sessions.first().id))
        return session().also { it.start(autoSignIn); runCurrent() }
    }

    private fun TestScope.recordStates(session: MaSession): List<SessionState> {
        val states = mutableListOf<SessionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.state.collect { states += it } }
        return states
    }

    private fun framesAt(url: String): List<Pair<String, JsonObject?>> = server.receivedAt.filter { it.first == url }
        .map { (_, frame) -> frame["command"]!!.jsonPrimitive.content to frame["args"]?.jsonObject }

    private fun tokensAt(url: String) = framesAt(url).mapNotNull { (_, args) -> args?.get("token")?.jsonPrimitive?.content }

    private fun commandsAt(url: String) = framesAt(url).map { it.first }

    private val MaSession.users get() = accounts.value.map { it.username }
    private val MaSession.active get() = accounts.value.singleOrNull { it.active }?.id
    private val MaSession.ready get() = assertIs<SessionState.Ready>(state.value)

    @Test fun aLegacySingleSessionIsOneActiveAccountAndStaysSignedIn() = runTest {
        mapOf("base_url" to URL, "username" to "dev", "token" to "tok-dev", "server_id" to "srv").forEach(settings::putString)
        val session = session()
        session.start(autoSignIn = true); runCurrent()
        assertEquals(listOf(Account(dev.id, URL, "dev", null, null, signedIn = true, active = true)), session.accounts.value)
        assertEquals("dev", session.ready.username)
        assertEquals(listOf("tok-dev"), tokensAt(URL_WS))
    }

    @Test fun signingInAsASecondUserKeepsTheFirst() = runTest {
        val session = session()
        session.start(autoSignIn = true)
        session.signIn(URL, "dev", "pw")
        session.leave()
        assertEquals(SignInResult.Success, session.signIn(URL, "guest", "pw"))
        assertEquals(listOf("dev", "guest"), session.users)
        assertEquals(guest.id, session.active)
        assertTrue(session.accounts.value.all { it.signedIn })
        assertEquals(StoredAccounts(listOf(dev, guest), guest.id), store.load())
    }

    @Test fun signingInAgainAsTheSameUserReplacesTheAccount() = runTest {
        val session = started(dev.copy(token = null), guest)
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw"))
        assertEquals(StoredAccounts(listOf(dev, guest), dev.id), store.load())
    }

    @Test fun signingInAgainEndsTheSignInItReplaces() = runTest {
        val session = started(dev.copy(token = "tok-earlier"), guest)
        session.leave()
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw")); runCurrent()
        assertEquals(StoredAccounts(listOf(dev, guest), dev.id), store.load())
        assertEquals(listOf("auth" to "tok-earlier", "auth/logout" to null), framesAt(URL_WS).takeLast(2).map { (command, args) -> command to args?.get("token")?.jsonPrimitive?.content })
        assertEquals("dev", session.ready.username)
        assertEquals("tok-dev", session.accessToken(URL))
    }

    @Test fun aReplacedSignInIsEndedAtTheAddressThatWorksNow() = runTest {
        val session = started(dev.copy(token = "tok-earlier"), autoSignIn = false)
        server.refusedUrls += URL_WS
        server.helloAt[OTHER_WS] = FakeMaServer.HELLO_2_10_16
        assertEquals(SignInResult.Success, session.signIn(OTHER, "dev", "pw")); runCurrent()
        assertEquals("tok-earlier", tokensAt(OTHER_WS).last())
        assertEquals("auth/logout", commandsAt(OTHER_WS).last())
        assertFalse(URL_WS in server.openedUrls)
        assertEquals(OTHER, session.ready.baseUrl)
    }

    @Test fun aReplacedSignInNeverGoesToAServerThatIsAnotherOneByThen() = runTest {
        val session = started(dev.copy(token = "tok-earlier"), autoSignIn = false)
        server.on("auth") {
            server.helloAt[URL_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
            Reply.Ok(buildJsonObject { put("authenticated", true) })
        }
        server.on("auth/login") {
            server.helloAt[URL_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
            Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-dev") })
        }
        assertEquals(SignInResult.Success, session.signIn(URL, "dev", "pw")); runCurrent()
        assertFalse("tok-earlier" in tokensAt(URL_WS))
        assertEquals("dev", session.ready.username)
    }

    @Test fun switchingToAnAccountDoesNotEndItsSignIn() = runTest {
        val session = started(dev, guest)
        session.use(guest.id); runCurrent()
        session.use(dev.id); runCurrent()
        assertFalse("auth/logout" in commandsAt(URL_WS))
    }

    @Test fun useAuthenticatesWithThatAccountsOwnToken() = runTest {
        val session = started(dev, guest)
        assertEquals(SignInResult.Success, session.use(guest.id))
        assertEquals("guest", session.ready.username)
        assertEquals(guest.id, session.active)
        assertEquals("tok-guest", session.accessToken(URL))
        assertEquals(listOf("tok-dev", "tok-guest"), tokensAt(URL_WS))
        assertFalse("auth/logout" in commandsAt(URL_WS))
    }

    @Test fun useOfAnAccountStoredWithoutAServerIdLearnsIt() = runTest {
        val session = started(dev, guest.copy(serverId = null))
        assertEquals(SignInResult.Success, session.use("$URL/guest"))
        assertEquals(StoredAccounts(listOf(dev, guest), guest.id), store.load())
    }

    @Test fun noTokenIsSentToAnotherAccountsServer() = runTest {
        val session = started(dev, away)
        assertEquals(SignInResult.Success, session.use(away.id))
        assertEquals(OTHER, session.ready.baseUrl)
        assertEquals(SignInResult.Success, session.use(dev.id))
        session.remove(away.id)
        assertEquals(setOf("tok-dev"), tokensAt(URL_WS).toSet())
        assertEquals(setOf("tok-away"), tokensAt(OTHER_WS).toSet())
    }

    @Test fun useNeverSendsTheTokenWhenAnotherServerAnswersAtTheAddress() = runTest {
        val session = started(dev, away)
        server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.use(away.id))
        assertTrue(framesAt(OTHER_WS).isEmpty())
        assertEquals(StoredAccounts(listOf(dev, away), dev.id), store.load())
        assertEquals(URL, session.ready.baseUrl)
    }

    @Test fun aSwitchToAnUnreachableServerReturnsToTheAccountThatWasInUse() = runTest {
        val session = started(dev, away)
        val states = recordStates(session)
        val before = session.accounts.value
        server.refusedUrls += OTHER_WS
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.use(away.id))
        assertEquals(listOf(URL, null, URL), states.map { (it as? SessionState.Ready)?.baseUrl })
        assertEquals(before, session.accounts.value)
        assertEquals("tok-dev", session.accessToken(URL))
        assertEquals(setOf("tok-dev"), tokensAt(URL_WS).toSet())
        assertEquals(SignInResult.Success, session.use(dev.id))
    }

    @Test fun whenTheAccountThatWasInUseFailsTooNobodyIsSignedInAndNothingIsTriedAgain() = runTest {
        val session = started(dev, away)
        server.refusedUrls += listOf(URL_WS, OTHER_WS)
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.use(away.id))
        assertIs<SessionState.SignedOut>(session.state.value)
        assertTrue(session.accounts.value.all { it.signedIn })
        val opens = server.openCount
        advanceTimeBy(120_000)
        assertEquals(opens, server.openCount)
        server.refusedUrls.clear()
        assertEquals(SignInResult.Success, session.use(dev.id))
    }

    @Test fun returningNeverSendsTheTokenToAnotherServer() = runTest {
        val session = started(dev, away)
        server.refusedUrls += OTHER_WS
        server.helloAt[URL_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        session.use(away.id)
        assertEquals(listOf("tok-dev"), tokensAt(URL_WS))
        assertIs<SessionState.SignedOut>(session.state.value)
        assertEquals(StoredAccounts(listOf(dev, away), dev.id), store.load())
    }

    @Test fun aCancelledSwitchReturnsToTheAccountThatWasInUse() = runTest {
        val session = started(dev, away)
        server.refusedUrls += OTHER_WS
        val switch = async { session.use(away.id) }
        runCurrent()
        assertIs<SessionState.SignedOut>(session.state.value)
        switch.cancel(); runCurrent()
        assertEquals(URL, session.ready.baseUrl)
        assertEquals(SignInResult.Success, session.use(dev.id))
    }

    /* The connection goes just as the new account is accepted, so the switch waits for the next one. */
    private fun TestScope.adoptedWithoutAConnection(session: MaSession) = async { session.use(guest.id) }.also {
        server.on("auth") {
            backgroundScope.launch {
                server.refuse = true
                server.drop()
            }
            Reply.Ok(buildJsonObject { put("authenticated", true) })
        }
        runCurrent()
        assertEquals(guest.id, session.accountId)
        assertIs<SessionState.Connecting>(session.state.value)
    }

    @Test fun aSwitchCancelledAfterTheNewAccountWasAcceptedStaysWithIt() = runTest {
        val session = started(dev, guest)
        val switch = adoptedWithoutAConnection(session)
        switch.cancel(); runCurrent()
        assertEquals(guest.id, session.accountId)
        server.refuse = false
        server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        advanceTimeBy(60_000)
        assertEquals("guest", session.ready.username)
        assertEquals("tok-guest", tokensAt(URL_WS).last())
    }

    @Test fun aSignOutAfterTheNewAccountWasAcceptedSignsNobodyBackIn() = runTest {
        val session = started(dev, guest)
        val switch = adoptedWithoutAConnection(session)
        server.refuse = false
        server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        session.signOut()
        assertIs<SignInResult.Failed>(switch.await())
        advanceTimeBy(60_000)
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test fun serversThatDoNotAnswerHoldASwitchForTenSecondsEach() = runTest {
        val session = started(dev, away)
        server.on("auth") { Reply.Silent }
        val start = currentTime
        val told = mutableListOf<Pair<SignInError, Long>>()
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.use(away.id) { error, returningTo ->
            assertEquals(dev.id, returningTo)
            told += error to currentTime - start
        })
        assertEquals(listOf(SignInError.UNREACHABLE to 10_000L), told)
        assertEquals(20_000, currentTime - start)
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test fun anAccountThatWasReconnectingGoesOnReconnecting() = runTest {
        val session = started(dev, away)
        server.refusedUrls += listOf(URL_WS, OTHER_WS)
        server.drop(); runCurrent()
        assertIs<SessionState.Connecting>(session.state.value)
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), session.use(away.id))
        assertIs<SessionState.Connecting>(session.state.value)
        server.refusedUrls.clear()
        advanceTimeBy(60_000)
        assertEquals("dev", session.ready.username)
        assertEquals(setOf("tok-dev"), tokensAt(URL_WS).toSet())
    }

    @Test fun anAccountRemovedDuringAFailingSwitchIsNotReturnedTo() = runTest {
        val session = started(dev, away)
        server.refusedUrls += OTHER_WS
        val switch = async { session.use(away.id) }
        runCurrent()
        session.remove(dev.id)
        assertEquals(SignInResult.Failed(SignInError.UNREACHABLE), switch.await())
        assertIs<SessionState.SignedOut>(session.state.value)
        assertEquals(listOf(away), store.load().accounts)
    }

    @Test fun aFailedSwitchWhileSignedOutSignsInToNoAccount() = runTest {
        val session = started(dev, away, autoSignIn = false)
        server.refusedUrls += OTHER_WS
        session.use(away.id)
        assertIs<SessionState.SignedOut>(session.state.value)
        assertTrue(framesAt(URL_WS).isEmpty())
    }

    @Test fun useOfTheAccountInUseChangesNothing() = runTest {
        val session = started(dev, guest)
        val states = recordStates(session)
        assertEquals(SignInResult.Success, session.use(dev.id))
        assertEquals(1, states.size)
        assertEquals(1, server.openCount)
    }

    @Test fun removingTheAccountInUseLogsOutAndDeletesIt() = runTest {
        val session = started(dev, guest)
        session.remove(dev.id)
        assertEquals(listOf("auth", "auth/logout"), commandsAt(URL_WS))
        assertEquals(listOf(guest), store.load().accounts)
        assertEquals(listOf("guest"), session.users)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
    }

    @Test fun removingAnotherAccountLogsOutWithItsOwnTokenAndKeepsTheRunningSession() = runTest {
        val session = started(dev, guest)
        val states = recordStates(session)
        session.remove(guest.id); runCurrent()
        val sent = framesAt(URL_WS)
        assertEquals(listOf("auth", "auth", "auth/logout"), sent.map { it.first })
        assertEquals(listOf("tok-dev", "tok-guest"), tokensAt(URL_WS))
        assertEquals(StoredAccounts(listOf(dev), dev.id, guest.prefill), store.load())
        assertEquals(1, states.size)
        assertEquals(1, server.openSocketCount)
    }

    @Test fun removingWithTheServerUnreachableStillDeletesTheAccount() = runTest {
        val session = started(dev, away)
        server.refusedUrls += OTHER_WS
        val start = currentTime
        session.remove(away.id)
        assertEquals(5_000, currentTime - start)
        assertEquals(listOf(dev), store.load().accounts)
        val opens = server.openCount
        advanceTimeBy(60_000)
        assertEquals(opens, server.openCount)
        assertEquals("dev", session.ready.username)
    }

    @Test fun removingNeverSendsTheTokenToAnotherServer() = runTest {
        val session = started(dev, away)
        server.helloAt[OTHER_WS] = """{"server_id":"someone-else","server_version":"2.10.16","schema_version":65}"""
        session.remove(away.id)
        assertTrue(framesAt(OTHER_WS).isEmpty())
        assertEquals(listOf(dev), store.load().accounts)
    }

    @Test fun removingTheLastAccountOffersItsAddressAndUsernameAlsoAfterARestart() = runTest {
        val session = started(dev, autoSignIn = false)
        session.remove(dev.id)
        assertEquals(emptyList(), session.accounts.value)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        val restarted = session()
        restarted.start(autoSignIn = true)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), restarted.state.value)
    }

    @Test fun anAccountRemovedWhileItIsBeingSwitchedToStaysRemoved() = runTest {
        val session = started(dev, guest, autoSignIn = false)
        server.on("auth") {
            store.save(store.load().without(guest))
            Reply.Ok(buildJsonObject { put("authenticated", true) })
        }
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.use(guest.id))
        assertEquals(listOf(dev), store.load().accounts)
        assertIs<SessionState.SignedOut>(session.state.value)
        assertNull(session.accessToken(URL))
    }

    @Test fun aSwitchDuringASignOutThatEndsAnAddressChangeIsLeftAlone() = runTest {
        val session = started(dev, away)
        server.refusedUrls += "wss://new.example.com/ws"
        val change = async { session.changeAddress("https://new.example.com") }
        runCurrent()
        server.onAt(URL_WS, "auth") { Reply.Silent }
        val signOut = launch { session.signOut() }
        runCurrent()
        assertIs<ChangeAddressResult.Failed>(change.await())
        server.onAt(URL_WS, "auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
        /* As in the app, where the switch clears the view model that signs out. */
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            session.state.first { it is SessionState.SignedOut }
            signOut.cancel()
        }
        assertEquals(SignInResult.Success, session.use(away.id))
        signOut.join(); runCurrent()
        assertEquals(OTHER, session.ready.baseUrl)
        assertEquals("tok-away", session.accessToken(OTHER))
        assertEquals(StoredAccounts(listOf(away), away.id), store.load())
        assertEquals(listOf("auth"), commandsAt(OTHER_WS))
        assertEquals("auth" to "tok-dev", framesAt(URL_WS).takeLast(2).first().let { (command, args) -> command to args!!["token"]!!.jsonPrimitive.content })
        assertEquals("auth/logout", commandsAt(URL_WS).last())
    }

    @Test fun aSignOutAsAnAddressChangeCommitsLogsOutAtTheNewAddress() = runTest {
        val session = started(dev)
        server.helloAt[OTHER_WS] = FakeMaServer.HELLO_2_10_16
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            session.accounts.first { it.single().baseUrl == OTHER }
            session.signOut()
        }
        session.changeAddress(OTHER); runCurrent()
        assertEquals(listOf("auth", "auth", "auth/logout"), commandsAt(OTHER_WS))
        assertEquals(emptyList(), store.load().accounts)
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test fun aRejectedTokenLeavesTheAccountListedAsSignedOut() = runTest {
        server.on("auth") { args ->
            if (args!!["token"]!!.jsonPrimitive.content == "tok-dev") Reply.Ok(buildJsonObject { put("authenticated", true) }) else Reply.Fail(23, "Invalid token")
        }
        val session = started(dev, guest)
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.use(guest.id))
        assertEquals(listOf(true, false), session.accounts.value.map { it.signedIn })
        assertEquals(StoredAccounts(listOf(dev, guest.copy(token = null)), dev.id), store.load())
        assertEquals("dev", session.ready.username)
        assertEquals(SignInResult.Success, session.use(dev.id))
    }

    @Test fun aTokenRejectedOnReconnectLeavesTheAccountListedAsSignedOut() = runTest {
        val session = started(dev, guest)
        server.on("auth") { Reply.Fail(23, "Invalid token") }
        server.drop(); advanceTimeBy(1_001)
        assertEquals(SessionState.SignedOut(Prefill(URL, "dev")), session.state.value)
        assertEquals(listOf("dev" to false, "guest" to true), session.accounts.value.map { it.username to it.signedIn })
    }

    @Test fun aSignedOutAccountCannotBeUsed() = runTest {
        val session = started(dev, guest.copy(token = null))
        assertEquals(SignInResult.Failed(SignInError.FAILED), session.use(guest.id))
        assertEquals("dev", session.ready.username)
    }

    @Test fun startWithoutAutoSignInListsTheAccountsSignedOut() = runTest {
        val session = started(dev, guest, autoSignIn = false)
        assertIs<SessionState.SignedOut>(session.state.value)
        assertEquals(listOf("dev", "guest"), session.users)
        assertTrue(session.accounts.value.all { it.signedIn })
        assertEquals(dev.id, session.active)
        assertEquals(0, server.openCount)
    }

    @Test fun startWithAutoSignInConnectsTheActiveAccount() = runTest {
        store.save(StoredAccounts(listOf(dev, guest), guest.id))
        val session = session()
        session.start(autoSignIn = true); runCurrent()
        assertEquals("guest", session.ready.username)
        assertEquals(listOf("tok-guest"), tokensAt(URL_WS))
    }

    @Test fun useDuringASignInIsBusy() = runTest {
        val session = started(dev, autoSignIn = false)
        server.on("auth/login") { Reply.Silent }
        val signIn = async { session.signIn(URL, "guest", "pw") }
        runCurrent()
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.use(dev.id))
        signIn.cancel()
    }

    @Test fun useDuringAnAddressChangeIsBusy() = runTest {
        val session = started(dev, guest)
        server.refusedUrls += OTHER_WS
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        assertEquals(SignInResult.Failed(SignInError.BUSY), session.use(guest.id))
        change.cancel()
    }

    @Test fun aSwitchPassesThroughSignedOutBeforeTheNewSessionIsReady() = runTest {
        val session = started(dev, guest)
        val states = recordStates(session)
        session.use(guest.id)
        assertEquals(listOf("dev", null, "guest"), states.map { (it as? SessionState.Ready)?.username })
        assertIs<SessionState.SignedOut>(states[1])
    }

    @Test fun anAccountEndsOnASignOutAndOnASwitchWhoseSignedOutWasMissed() = runTest {
        fun accounts(active: StoredSession) = StoredAccounts(listOf(dev, guest), active.id).accounts.map {
            Account(it.id, it.baseUrl, it.username, null, null, signedIn = true, active = it == active)
        }
        val ready = SessionState.Ready(ServerInfo("srv", "2.10.16", 65), "dev", 1, URL)
        val state = MutableStateFlow<SessionState>(ready)
        val accounts = MutableStateFlow(accounts(dev))
        var ends = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { accountEnds(state, accounts).collect { ends++ } }
        assertEquals(0, ends)
        state.value = SessionState.Connecting(URL, "dev")
        state.value = ready.copy(seq = 2)
        assertEquals(0, ends)
        accounts.value = accounts(guest)
        state.value = ready.copy(username = "guest", seq = 3)
        assertEquals(1, ends)
        state.value = SessionState.SignedOut()
        assertEquals(2, ends)
    }

    @Test fun leaveKeepsTheTokenAndOffersTheAddress() = runTest {
        val session = started(dev, guest)
        session.leave(); runCurrent()
        assertEquals(SessionState.SignedOut(Prefill(URL, "")), session.state.value)
        assertNull(session.accessToken(URL))
        assertEquals(StoredAccounts(listOf(dev, guest), dev.id), store.load())
        assertFalse("auth/logout" in commandsAt(URL_WS))
        assertEquals(0, server.openSocketCount)
    }

    @Test fun leaveForAnAccountOffersItsAddressAndUsername() = runTest {
        val session = started(dev, away.copy(token = null))
        session.leave(away.id)
        assertEquals(SessionState.SignedOut(Prefill(OTHER, "dev")), session.state.value)
    }

    @Test fun leaveDuringAnAddressChangeFreesTheSignIn() = runTest {
        val session = started(dev)
        server.refusedUrls += OTHER_WS
        val change = async { session.changeAddress(OTHER) }
        runCurrent()
        session.leave()
        assertEquals(ChangeAddressResult.Failed(ChangeAddressError.NOT_SIGNED_IN), change.await())
        assertEquals(SignInResult.Success, session.signIn(URL, "guest", "pw"))
    }

    @Test fun theDisplayNameAndAvatarAreReadOnEveryAuthenticationAndSaved() = runTest {
        var name: String? = "Dev Listener"
        server.on("auth") {
            Reply.Ok(
                buildJsonObject {
                    put("authenticated", true)
                    putJsonObject("user") { put("username", "dev"); put("display_name", name); put("avatar_url", "$URL/dev.png") }
                },
            )
        }
        val session = started(dev)
        fun shown() = session.accounts.value.single().let { it.displayName to it.avatarUrl }
        assertEquals("Dev Listener" to "$URL/dev.png", shown())
        assertEquals(dev.copy(displayName = "Dev Listener", avatarUrl = "$URL/dev.png"), store.load().active)
        name = null
        server.drop(); advanceTimeBy(1_001)
        assertEquals(null to "$URL/dev.png", shown())
        assertEquals("dev", session.accounts.value.single().name)
    }

    @Test fun signInStoresTheUsernameAsTheServerWritesIt() = runTest {
        server.on("auth/login") {
            Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-dev"); putJsonObject("user") { put("username", "dev") } })
        }
        val session = started(dev, autoSignIn = false)
        session.signIn(URL, "Dev", "pw")
        assertEquals(listOf(dev), store.load().accounts)
    }

    @Test fun theTokenIsGivenOnlyForTheAddressOfTheSessionInUse() = runTest {
        val session = started(dev, away)
        assertEquals("tok-dev", session.accessToken(URL))
        assertNull(session.accessToken(OTHER))
        session.use(away.id)
        assertNull(session.accessToken(URL))
        assertEquals("tok-away", session.accessToken(OTHER))
    }

    @Test fun noTokenIsInAnAccountOrAState() = runTest {
        val session = started(dev, guest)
        assertFalse("tok-" in session.accounts.value.toString() + session.state.value)
    }
}
