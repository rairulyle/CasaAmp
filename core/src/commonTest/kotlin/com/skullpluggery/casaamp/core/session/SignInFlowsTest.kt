package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val HELLO_DEV = """{"server_id":"srv","server_version":"2.12.0.dev1","schema_version":147,"name":"Home"}"""
private const val RETURN = "http://127.0.0.1:40001/CODE0001/return"

@OptIn(ExperimentalCoroutinesApi::class)
class SignInFlowsTest {
    private val place = CheckedServer("https://music.example.com", "Home", "srv")
    private val homeAssistant = BrowserMethod("homeassistant", "Home Assistant")

    /* `onReturn` stays after a close, as the real door's does; `isOpen` tells whether anyone still waits. */
    private class Door : ReturnDoor {
        var onReturn: ((String, String) -> (() -> Unit)?)? = null
        var onLost: () -> Unit = {}
        var refuses = false
        var isOpen = false

        override suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?, onLost: () -> Unit): OpenDoor? {
            if (refuses) return null
            this.onReturn = onReturn
            this.onLost = onLost
            isOpen = true
            return object : OpenDoor {
                override val address = RETURN

                override fun close() {
                    isOpen = false
                }
            }
        }

        fun comesBack(secret: String, query: String) = onReturn!!(secret, query)?.invoke() != null
    }

    private val ended = mutableListOf<String>()

    private fun end(handover: Handover) {
        ended += handover.token
    }

    private fun json(text: String) = Reply.Ok(maJson.parseToJsonElement(text))

    private fun FakeMaServer.asked(command: String) = received.filter { it.string("command") == command }.map { it["args"] as? JsonObject }

    private fun TestScope.calls(server: FakeMaServer) = SignInCalls(MaClient(server, backgroundScope), "CasaAmp on Test", offersApproval = true, offersHomeAssistant = true)

    private fun TestScope.settle() {
        advanceTimeBy(1)
        runCurrent()
    }

    private fun FakeMaServer.startsInBrowser(state: String? = "n.state") = on("auth/authorization_url") {
        json("""{"authorization_url":"https://ha.example.com/auth/authorize?x=1"${state?.let { ""","state":"$it"""" }.orEmpty()}}""")
    }

    private fun FakeMaServer.secret() = asked("auth/authorization_url").last()?.string("return_url").orEmpty().substringAfterLast('/')

    @Test fun theOfferIsAskedOfTheCommandTheServerHas() = runTest {
        val old = FakeMaServer().apply { on("auth/providers") { json("""[{"provider_id":"homeassistant","provider_type":"homeassistant","requires_redirect":true}]""") } }
        assertEquals(SignInOffer(inBrowser = listOf(homeAssistant)), calls(old).offer(place))
        val new = FakeMaServer(HELLO_DEV).apply { on("auth/signin_methods") { json("""{"methods":[],"password_enabled":false}""") } }
        assertEquals(SignInOffer(password = false, approval = true), calls(new).offer(place))
    }

    @Test fun aServerMayNotSayWhatItOffers() = runTest {
        assertNull(calls(FakeMaServer()).offer(place))
        assertNull(calls(FakeMaServer().apply { refuse = true }).offer(place))
    }

    @Test fun nothingIsAskedOfAnotherServerAtTheAddress() = runTest {
        val other = FakeMaServer(HELLO_DEV.replace("\"srv\"", "\"other\""))
        assertNull(calls(other).offer(place))
        assertNull(calls(other).begin(place, homeAssistant, RETURN))
        assertTrue(other.received.isEmpty())
    }

    @Test fun aReleasedServerHandsTheBrowserTheToken() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        val signIn = BrowserSignIn(calls(server), door, backgroundScope, ::end)
        signIn.start(place, homeAssistant)
        assertIs<BrowserSignIn.State.Starting>(signIn.state.value)
        settle()
        val waiting = assertIs<BrowserSignIn.State.Waiting>(signIn.state.value)
        assertEquals("https://ha.example.com/auth/authorize?x=1" to true, waiting.url to waiting.bringsToken)
        assertEquals(setOf("provider_id", "return_url"), server.asked("auth/authorization_url").single()?.keys)
        assertEquals("$RETURN/${server.secret()}", server.asked("auth/authorization_url").single()?.string("return_url"))

        assertTrue(door.comesBack(server.secret(), "code=tok-1"))
        val handover = signIn.tokens.first()
        assertEquals(place to "tok-1", handover.server to handover.token)
        settle()
        assertEquals(BrowserSignIn.State.Off, signIn.state.value)
        assertFalse(door.isOpen)
    }

    @Test fun aNewerServerHandsTheBrowserACodeThatOnlyThisAppCanUse() = runTest {
        val server = FakeMaServer(HELLO_DEV).apply {
            startsInBrowser()
            on("auth/exchange") { json("""{"success":true,"access_token":"tok-2"}""") }
        }
        val door = Door()
        val signIn = BrowserSignIn(calls(server), door, backgroundScope, ::end)
        signIn.start(place, homeAssistant)
        settle()
        assertFalse(assertIs<BrowserSignIn.State.Waiting>(signIn.state.value).bringsToken)
        val started = server.asked("auth/authorization_url").single()!!
        assertEquals("S256", started.string("code_challenge_method"))
        assertTrue(door.comesBack(server.secret(), "code=once&state=n.state"))
        assertEquals("tok-2", signIn.tokens.first().token)
        val exchanged = server.asked("auth/exchange").single()!!
        assertEquals(listOf("n.state", "once", "CasaAmp on Test"), listOf("state", "code", "device_name").map(exchanged::string))
        assertEquals(started.string("code_challenge"), pkceChallenge(exchanged.string("code_verifier")!!))
        assertFalse(exchanged.string("code_verifier")!! in started.toString())
    }

    @Test fun aForgedReturnIsRefusedAndTheSignInGoesOnWaiting() = runTest {
        val server = FakeMaServer(HELLO_DEV).apply { startsInBrowser() }
        val door = Door()
        val signIn = BrowserSignIn(calls(server), door, backgroundScope, ::end)
        signIn.start(place, homeAssistant)
        settle()
        assertFalse(door.comesBack("made-up", "code=stolen&state=n.state"))
        assertFalse(door.comesBack(server.secret(), "code=stolen&state=n.other"))
        settle()
        assertIs<BrowserSignIn.State.Waiting>(signIn.state.value)
        assertTrue(server.asked("auth/exchange").isEmpty())
    }

    @Test fun aReturnCountsOnce() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        BrowserSignIn(calls(server), door, backgroundScope, ::end).start(place, homeAssistant)
        settle()
        assertTrue(door.comesBack(server.secret(), "code=tok-1"))
        assertFalse(door.comesBack(server.secret(), "code=tok-2"))
    }

    @Test fun aSignInInTheBrowserEndsForEveryReason() = runTest {
        suspend fun ends(server: FakeMaServer, door: Door = Door(), then: suspend (Door) -> Unit): BrowserSignIn.State {
            val signIn = BrowserSignIn(calls(server), door, backgroundScope, ::end)
            signIn.start(place, homeAssistant)
            settle()
            then(door)
            settle()
            assertFalse(door.isOpen)
            return signIn.state.value
        }
        val coded = FakeMaServer(HELLO_DEV).apply { startsInBrowser() }
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.REFUSED), ends(coded) { it.comesBack(coded.secret(), "error=access_denied&state=n.state") })
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.EXPIRED), ends(coded) { advanceTimeBy(browserSignInLifetime + 1.seconds) })
        coded.on("auth/exchange") { json("""{"success":false,"error":"expired"}""") }
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.FAILED), ends(coded) { it.comesBack(coded.secret(), "code=c&state=n.state") })
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.FAILED), ends(coded, Door().apply { refuses = true }) {})
        coded.on("auth/authorization_url") { json("""{"authorization_url":null,"error":"Invalid return_url"}""") }
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.FAILED), ends(coded) {})
        coded.on("auth/authorization_url") { json("""{"authorization_url":"intent://steal#Intent;end","state":"n.state"}""") }
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.FAILED), ends(coded) {})
        coded.startsInBrowser(state = null)
        assertEquals(BrowserSignIn.State.Stopped(SignInStop.FAILED), ends(coded) {})
    }

    @Test fun aCanceledSignInInTheBrowserTakesNoReturn() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        val signIn = BrowserSignIn(calls(server), door, backgroundScope, ::end)
        signIn.start(place, homeAssistant)
        settle()
        signIn.cancel()
        settle()
        assertEquals(BrowserSignIn.State.Off, signIn.state.value)
        assertFalse(door.isOpen)
    }

    private fun TestScope.waiting(server: FakeMaServer, door: Door, scope: CoroutineScope = backgroundScope): BrowserSignIn =
        BrowserSignIn(calls(server), door, scope, ::end).also {
            it.start(place, homeAssistant)
            settle()
            assertIs<BrowserSignIn.State.Waiting>(it.state.value)
        }

    @Test fun anAddressThatIsLostEndsTheSignIn() = runTest {
        val door = Door()
        val signIn = waiting(FakeMaServer().apply { startsInBrowser(state = null) }, door)
        door.onLost()
        settle()
        assertEquals<BrowserSignIn.State>(BrowserSignIn.State.Stopped(SignInStop.FAILED), signIn.state.value)
    }

    @Test fun aTokenThatComesAfterCancelOrTooLateIsEnded() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        listOf<(BrowserSignIn) -> Unit>({ it.cancel() }, { advanceTimeBy(browserSignInLifetime + 1.seconds) }).forEachIndexed { late, ends ->
            val signIn = waiting(server, door)
            ends(signIn)
            settle()
            assertFalse(door.isOpen)
            assertTrue(door.comesBack(server.secret(), "code=late-$late"))
            assertFalse(door.comesBack(server.secret(), "code=again"))
        }
        assertEquals(listOf("late-0", "late-1"), ended)
    }

    @Test fun aTokenThatComesInTheMomentOfCancelIsEnded() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        val signIn = waiting(server, door)
        assertTrue(door.comesBack(server.secret(), "code=crossed"))
        signIn.cancel()
        settle()
        assertEquals(listOf("crossed"), ended)
    }

    @Test fun aCodeExchangedWhileItIsCanceledIsEnded() = runTest {
        val server = FakeMaServer(HELLO_DEV).apply { startsInBrowser() }
        val door = Door()
        val signIn = waiting(server, door)
        server.on("auth/exchange") {
            signIn.cancel()
            json("""{"success":true,"access_token":"exchanged"}""")
        }
        assertTrue(door.comesBack(server.secret(), "code=c&state=n.state"))
        settle()
        assertEquals(listOf("exchanged"), ended)
        assertEquals(BrowserSignIn.State.Off, signIn.state.value)
    }

    @Test fun aTokenNobodyTakesIsEndedWithItsScreen() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        val screen = CoroutineScope(backgroundScope.coroutineContext + Job())
        waiting(server, door, screen)
        assertTrue(door.comesBack(server.secret(), "code=untaken"))
        settle()
        assertTrue(ended.isEmpty())
        screen.cancel()
        settle()
        assertEquals(listOf("untaken"), ended)
    }

    @Test fun aTokenGivenBeforeCancelIsNotWantedAfterIt() = runTest {
        val server = FakeMaServer().apply { startsInBrowser(state = null) }
        val door = Door()
        val signIn = waiting(server, door)
        assertTrue(door.comesBack(server.secret(), "code=tok"))
        settle()
        signIn.cancel()
        assertFalse(signIn.tokens.first().isWanted)
    }

    @Test fun anApprovalThatArrivesWhileItIsCanceledIsEnded() = runTest {
        val server = approving()
        lateinit var signIn: ApprovalSignIn
        server.on("auth/device/poll") {
            signIn.cancel()
            json("""{"success":true,"status":"approved","access_token":"approved"}""")
        }
        signIn = approval(server)
        advanceTimeBy(3.seconds)
        runCurrent()
        assertEquals(listOf("approved"), ended)
        assertEquals(ApprovalSignIn.State.Off, signIn.state.value)
        advanceTimeBy(1.minutes)
        assertEquals(1, server.asked("auth/device/poll").size)
    }

    @Test fun anotherServerAtTheAddressIsNotAskedForTheApproval() = runTest {
        val server = approving(lifetime = 20)
        val signIn = approval(server)
        server.helloJson = HELLO_DEV.replace("\"srv\"", "\"other\"")
        server.drop()
        advanceTimeBy(15.seconds)
        runCurrent()
        assertTrue(server.openCount >= 2)
        assertTrue(server.asked("auth/device/poll").isEmpty())
        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals<ApprovalSignIn.State>(ApprovalSignIn.State.Stopped(SignInStop.EXPIRED), signIn.state.value)
    }

    private var status = "pending"

    private fun approving(lifetime: Int = 600) = FakeMaServer(HELLO_DEV).apply {
        on("auth/device/start") {
            json("""{"device_code":"secret-code","user_code":"ABCD2345","verification_url":"https://music.example.com/?user_code=ABCD2345","expires_in":$lifetime,"interval":2}""")
        }
        on("auth/device/poll") {
            json(if (status == "approved") """{"success":true,"status":"approved","access_token":"tok-3"}""" else """{"success":false,"status":"$status"}""")
        }
    }

    private fun TestScope.approval(server: FakeMaServer) =
        ApprovalSignIn(calls(server), backgroundScope, ::end, testScheduler.timeSource).also {
            it.start(place)
            assertEquals(ApprovalSignIn.State.Starting, it.state.value)
            settle()
        }

    @Test fun anApprovedSignInHandsOverItsToken() = runTest {
        val server = approving()
        val signIn = approval(server)
        assertEquals(ApprovalSignIn.State.Waiting("ABCD2345", "https://music.example.com/?user_code=ABCD2345", 599), signIn.state.value.let { (it as ApprovalSignIn.State.Waiting).copy(secondsLeft = 599) })
        assertEquals("CasaAmp on Test", server.asked("auth/device/start").single()?.string("device_name"))
        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(5, server.asked("auth/device/poll").size)
        assertTrue(assertIs<ApprovalSignIn.State.Waiting>(signIn.state.value).secondsLeft in 588..591)
        status = "approved"
        assertEquals("tok-3", signIn.tokens.first().token)
        settle()
        assertEquals(ApprovalSignIn.State.Off, signIn.state.value)
        val polls = server.asked("auth/device/poll").size
        advanceTimeBy(1.minutes)
        assertEquals(polls, server.asked("auth/device/poll").size)
    }

    @Test fun aRefusedAndAnExpiredSignInSaySo() = runTest {
        listOf("denied" to SignInStop.REFUSED, "expired" to SignInStop.EXPIRED).forEach { (answer, why) ->
            status = "pending"
            val signIn = approval(approving())
            status = answer
            advanceTimeBy(3.seconds)
            runCurrent()
            assertEquals<ApprovalSignIn.State>(ApprovalSignIn.State.Stopped(why), signIn.state.value)
        }
    }

    @Test fun aServerThatStopsAnsweringLeavesItToExpire() = runTest {
        val server = approving(lifetime = 20)
        val signIn = approval(server)
        server.refuse = true
        server.drop()
        advanceTimeBy(19.seconds)
        runCurrent()
        assertIs<ApprovalSignIn.State.Waiting>(signIn.state.value)
        advanceTimeBy(2.seconds + 1.milliseconds)
        runCurrent()
        assertEquals<ApprovalSignIn.State>(ApprovalSignIn.State.Stopped(SignInStop.EXPIRED), signIn.state.value)
    }

    @Test fun aDroppedConnectionIsMadeAgainAndTheSignInGoesOn() = runTest {
        val server = approving()
        val signIn = approval(server)
        server.drop()
        status = "approved"
        assertEquals("tok-3", signIn.tokens.first().token)
    }

    @Test fun aCanceledApprovalIsAskedForNoMore() = runTest {
        val server = approving()
        val signIn = approval(server)
        signIn.cancel()
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(ApprovalSignIn.State.Off, signIn.state.value)
        assertTrue(server.asked("auth/device/poll").isEmpty())
    }

    @Test fun aSignInThatCannotStartFails() = runTest {
        val server = approving().apply { on("auth/device/start") { Reply.Fail(19, "Too many sign-ins of devices are pending") } }
        assertEquals<ApprovalSignIn.State>(ApprovalSignIn.State.Stopped(SignInStop.FAILED), approval(server).state.value)
        assertEquals<ApprovalSignIn.State>(ApprovalSignIn.State.Stopped(SignInStop.FAILED), ApprovalSignIn(calls(FakeMaServer().apply { refuse = true }), backgroundScope, ::end).also {
            it.start(place)
            advanceTimeBy(1.minutes)
            runCurrent()
        }.state.value)
    }
}
