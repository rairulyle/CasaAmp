package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.CertificateUntrustedException
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.APPROVAL_FROM_ANOTHER_DEVICE
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserSignIn
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.OpenDoor
import com.skullpluggery.casaamp.core.session.ReturnDoor
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.StoredAccounts
import com.skullpluggery.casaamp.core.session.StoredSession
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.HOME_ASSISTANT_SIGN_IN
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.core.session.SignInStop
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.signin.FakePortal
import com.skullpluggery.casaamp.signin.SignInPortal
import com.skullpluggery.casaamp.signin.testTexts
import com.skullpluggery.casaamp.ui.tv.connect.hasButton
import com.skullpluggery.casaamp.ui.tv.connect.nothingWorks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val GOOD_TOKEN = "good-token"
private const val HELLO = """{"server_id":"srv","server_version":"2.10.16","schema_version":65,"name":"Home"}"""

/* A Music Assistant server that accepts GOOD_TOKEN and any password unless `loginAccepted` is off, answering only
   when the test lets it. */
private class FakeServer(private val scope: CoroutineScope) : MaSocketFactory {
    var authGate = CompletableDeferred(Unit)
    var loginGate = CompletableDeferred(Unit)
    var loginAccepted = true
    var reachable = true
    var wantsCertificate = false
    var localNetworkDenied = false
    var untrusted = false
    val commands = mutableListOf<String>()
    var schema = 65
    val replies = mutableMapOf<String, String>()
    var returnUrl = ""

    override suspend fun open(url: String): MaSocket {
        if (!reachable) throw IOException("unreachable")
        if (localNetworkDenied) throw LocalNetworkDeniedException()
        if (wantsCertificate) throw ClientCertificateRequiredException()
        if (untrusted) throw CertificateUntrustedException()
        val frames = Channel<String>(Channel.UNLIMITED)
        frames.trySend(HELLO.replace("65", "$schema"))
        return object : MaSocket {
            override val incoming: Flow<String> = frames.receiveAsFlow()

            override suspend fun send(text: String) {
                val frame = Json.parseToJsonElement(text).jsonObject
                val id = frame.getValue("message_id").jsonPrimitive.content
                val args = frame["args"] as? JsonObject
                val command = frame.getValue("command").jsonPrimitive.content
                commands += command
                val (gate, reply) = when (command) {
                    "auth" -> authGate to if (args?.get("token")?.jsonPrimitive?.content in setOf(GOOD_TOKEN, "tok-typed")) {
                        """{"message_id":"$id","result":{"authenticated":true,"user":{"username":"listener"}}}"""
                    } else {
                        """{"message_id":"$id","error_code":23,"details":"Invalid token"}"""
                    }
                    "auth/login" -> loginGate to """{"message_id":"$id","result":${if (loginAccepted) """{"success":true,"access_token":"tok-typed"}""" else """{"success":false}"""}}"""
                    in replies -> {
                        returnUrl = args?.get("return_url")?.jsonPrimitive?.content ?: returnUrl
                        CompletableDeferred(Unit) to """{"message_id":"$id","result":${replies[command]}}"""
                    }
                    else -> CompletableDeferred(Unit) to """{"message_id":"$id","error_code":12,"details":"unknown"}"""
                }
                scope.launch {
                    gate.await()
                    frames.trySend(reply)
                }
            }

            override suspend fun close() {
                frames.close()
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val portal = FakePortal()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private data class Setup(val viewModel: ConnectViewModel, val session: MaSession, val server: FakeServer)

    private var hasBrowser = true
    private var television = true
    private var lan: String? = "192.0.2.20"
    private var offersApproval = true
    private var offersHomeAssistant = true
    private var browserCanKeepNothing = true
    private val door = object : ReturnDoor {
        var onReturn: ((String, String) -> (() -> Unit)?)? = null
        var isOpen = false

        override suspend fun open(onReturn: (secret: String, query: String) -> (() -> Unit)?, onLost: () -> Unit): OpenDoor {
            this.onReturn = onReturn
            isOpen = true
            return object : OpenDoor {
                override val address = "http://127.0.0.1:40009/return"

                override fun close() {
                    isOpen = false
                }
            }
        }
    }

    private var answers = true

    private var access = LocalNetworkAccess.NOT_NEEDED
    private val localNetwork = LocalNetworkPermission(MapSettings()) { access }

    private fun loseLocalNetwork() {
        access = LocalNetworkAccess.MISSING
        localNetwork.refresh()
    }

    @Test fun arrivingWithoutAnAddressAsksForTheLocalNetworkToFindServers() = runTest(dispatcher) {
        loseLocalNetwork()
        newSetup().viewModel.arrived()
        assertTrue(localNetwork.state.value.explaining)
    }

    @Test fun arrivingWithAnAddressAsksForNothing() = runTest(dispatcher) {
        loseLocalNetwork()
        val viewModel = newSetup().viewModel
        Snapshot.withMutableSnapshot { viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        viewModel.arrived()
        assertFalse(localNetwork.state.value.explaining)
    }

    @Test fun aSignInThatNeededTheLocalNetworkIsMadeAgainOnceItIsAllowed() = runTest(dispatcher) {
        loseLocalNetwork()
        val setup = newSetup()
        setup.server.localNetworkDenied = true
        Snapshot.withMutableSnapshot {
            listOf(setup.viewModel.address to "http://192.0.2.1:8095", setup.viewModel.username to "dev", setup.viewModel.password to "pw")
                .forEach { (field, text) -> field.setTextAndPlaceCursorAtEnd(text) }
        }
        setup.viewModel.signIn(); runCurrent()
        assertEquals(SignInError.LOCAL_NETWORK, setup.viewModel.ui.value.error)
        assertTrue(localNetwork.state.value.explaining)
        setup.server.localNetworkDenied = false
        access = LocalNetworkAccess.GRANTED
        localNetwork.answered(); runCurrent()
        assertTrue(setup.viewModel.ui.value.signingIn || setup.session.state.value !is SessionState.SignedOut)
    }

    private fun TestScope.newSetup(
        savedState: SavedStateHandle = SavedStateHandle(),
        store: SettingsSessionStore = SettingsSessionStore(MapSettings()),
    ): Setup {
        val server = FakeServer(backgroundScope)
        val session = MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope)
        session.start()
        val calls = SignInCalls(MaClient(server, backgroundScope), "CasaAmp on Test", offersApproval, offersHomeAssistant)
        val end = { unused: Handover -> session.discardToken(unused.server.baseUrl, unused.server.serverId, unused.token) }
        val viewModel = ConnectViewModel(
            session = session,
            serverSource = { emptyFlow() },
            confirmServer = { false },
            serverInfo = {
                if (server.localNetworkDenied) throw LocalNetworkDeniedException()
                if (server.wantsCertificate) throw ClientCertificateRequiredException()
                if (server.untrusted) throw CertificateUntrustedException()
                ServerInfo("srv", "2.10.16", 65, "Home").takeIf { answers }
            },
            newDeviceSignIn = { scope -> DeviceSignIn(portal, { lan }, { testTexts }, calls, end, scope, dispatcher) },
            newBrowserSignIn = { scope -> BrowserSignIn(calls, door, scope, end) },
            calls = calls,
            television = television,
            hasBrowser = hasBrowser,
            browserCanKeepNothing = { browserCanKeepNothing },
            deviceName = "CasaAmp on Test",
            savedState = savedState,
            localNetwork = localNetwork,
        )
        runCurrent()
        return Setup(viewModel, session, server)
    }

    private fun TestScope.waitingOnConnect(savedState: SavedStateHandle = SavedStateHandle()): Setup {
        val setup = newSetup(savedState)
        val viewModel = setup.viewModel
        Snapshot.withMutableSnapshot { viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        viewModel.setShown(true)
        viewModel.connect(); settle()
        assertIs<DeviceSignIn.State.Waiting>(viewModel.otherDevice.value)
        return setup
    }

    private fun TestScope.offering(schema: Int, methods: String, passwords: Boolean = true): Setup {
        val setup = newSetup()
        setup.server.schema = schema
        if (schema >= 145) {
            setup.server.replies["auth/signin_methods"] = """{"methods":[$methods],"password_enabled":$passwords}"""
        } else {
            setup.server.replies["auth/providers"] = """[$methods]"""
        }
        setup.server.replies["auth/authorization_url"] = """{"authorization_url":"https://ha.example.com/authorize","state":"w.s"}"""
        setup.server.replies["auth/device/start"] = """{"device_code":"d","user_code":"ABCD2345","verification_url":"https://music.example.com/?user_code=ABCD2345","expires_in":600,"interval":2}"""
        setup.server.replies["auth/device/poll"] = """{"success":false,"status":"pending"}"""
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        setup.viewModel.setShown(true)
        setup.viewModel.connect()
        settle()
        return setup
    }

    private fun TestScope.settle() {
        advanceTimeBy(1_000); runCurrent()
    }

    private val homeAssistant = """{"provider_id":"homeassistant","provider_type":"homeassistant","requires_redirect":true}"""

    /* As on a device, where what the model starts runs before its constructor is done. */
    @Test fun itOpensWhileConnected() = runTest(dispatcher) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = SettingsSessionStore(MapSettings())
        store.save(StoredSession("https://music.example.com", "listener", GOOD_TOKEN, "srv").let { StoredAccounts(listOf(it), it.id) })
        val setup = newSetup(SavedStateHandle(mapOf("typed" to arrayListOf("", "", "https://music.example.com", "listener"))), store)
        assertIs<SessionState.Ready>(setup.session.state.value)
        settle()
        assertEquals("https://music.example.com", setup.viewModel.server.value?.baseUrl)
    }

    @Test fun everyWayToSignInShowsOnceTheLocalNetworkIsAllowed() = runTest(dispatcher) {
        loseLocalNetwork()
        val setup = newSetup()
        setup.server.localNetworkDenied = true
        setup.server.schema = 133
        setup.server.replies["auth/providers"] = "[$homeAssistant]"
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("http://192.0.2.1:8095") }
        setup.viewModel.setShown(true)
        settle()
        assertEquals(SignInError.LOCAL_NETWORK, setup.viewModel.ui.value.error)
        assertFalse(localNetwork.state.value.explaining, "nothing asks while an address is typed")
        setup.server.localNetworkDenied = false
        access = LocalNetworkAccess.GRANTED
        localNetwork.refresh()
        settle()
        setup.viewModel.connect(); settle()
        assertEquals(null, setup.viewModel.ui.value.error)
        assertEquals(1, setup.viewModel.ways.value.offer.inBrowser.size)
        assertIs<DeviceSignIn.State.Waiting>(setup.viewModel.otherDevice.value)
        assertIs<SessionState.SignedOut>(setup.session.state.value)
    }

    @Test fun aServerWithPasswordsAloneShowsNothingNew() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        assertEquals(ConnectViewModel.WaysUi(), setup.viewModel.ways.value)
    }

    @Test fun signingInWithHomeAssistantUsesTheBrowserAndGivesOneAccount() = runTest(dispatcher) {
        val (viewModel, session, server) = offering(133, homeAssistant)
        assertIs<DeviceSignIn.State.Waiting>(viewModel.otherDevice.value)
        val method = viewModel.ways.value.offer.inBrowser.single()
        viewModel.signInWith(method)
        settle()
        assertEquals("https://ha.example.com/authorize", viewModel.pages.first().url)
        viewModel.setShown(false)
        settle()
        door.onReturn!!(server.returnUrl.substringAfterLast('/'), "code=$GOOD_TOKEN")!!()
        settle()
        assertIs<SessionState.Ready>(session.state.value)
        assertEquals(listOf("listener"), session.accounts.value.map { it.username })
        assertEquals(false, door.isOpen)
    }

    @Test fun aTokenThatComesAfterCancelOrTogetherWithItSignsNobodyInAndIsEnded() = runTest(dispatcher) {
        listOf(true, false).forEach { cancelFirst ->
            val (viewModel, session, server) = offering(133, homeAssistant)
            viewModel.signInWith(viewModel.ways.value.offer.inBrowser.single())
            settle()
            val comesBack = { door.onReturn!!(server.returnUrl.substringAfterLast('/'), "code=$GOOD_TOKEN")!!() }
            if (cancelFirst) viewModel.cancelOtherWay().also { settle(); comesBack() } else comesBack().also { viewModel.cancelOtherWay() }
            settle()
            assertIs<SessionState.SignedOut>(session.state.value)
            assertEquals(listOf("auth", "auth/logout"), server.commands.takeLast(2))
        }
    }

    @Test fun aBrowserThatKeepsTheSignInIsSpokenOf() = runTest(dispatcher) {
        listOf(true, false).forEach { canKeepNothing ->
            browserCanKeepNothing = canKeepNothing
            val viewModel = offering(133, homeAssistant).viewModel
            assertEquals(false, viewModel.ways.value.browserKeepsSignIn)
            viewModel.signInWith(viewModel.ways.value.offer.inBrowser.single())
            settle()
            assertEquals(!canKeepNothing, viewModel.ways.value.browserKeepsSignIn)
        }
        val coded = offering(147, homeAssistant).viewModel
        coded.signInWith(coded.ways.value.offer.inBrowser.single())
        settle()
        assertEquals(false, coded.ways.value.browserKeepsSignIn)
    }

    @Test fun aSignInInTheBrowserThatIsCanceledTakesNoReturn() = runTest(dispatcher) {
        val viewModel = offering(133, homeAssistant).viewModel
        viewModel.signInWith(viewModel.ways.value.offer.inBrowser.single())
        settle()
        viewModel.cancelOtherWay()
        settle()
        assertEquals(false, door.isOpen)
        assertEquals(BrowserSignIn.State.Off, viewModel.ways.value.browser)
    }

    @Test fun withoutABrowserHomeAssistantIsLeftToTheOtherDevicesPage() = runTest(dispatcher) {
        hasBrowser = false
        val viewModel = offering(145, homeAssistant, passwords = false).viewModel
        assertEquals(SignInOffer(password = false), viewModel.ways.value.offer)
        assertEquals(false, viewModel.ways.value.noWay)
        assertEquals(true, "Sign in with Home Assistant" in portal.page!!.html)
    }

    @Test fun aServerWithNothingThatWorksHereSaysSo() = runTest(dispatcher) {
        assertEquals(true, offering(145, "", passwords = false).viewModel.ways.value.noWay)
    }

    @Test fun withApprovalSwitchedOffANewerServerIsAsAReleasedOne() = runTest(dispatcher) {
        offersApproval = APPROVAL_FROM_ANOTHER_DEVICE
        listOf(true, false).forEach { browser ->
            hasBrowser = browser
            val viewModel = offering(147, homeAssistant).viewModel
            val offer = viewModel.ways.value.offer
            assertEquals(false, offer.approval)
            assertEquals(true, offer.password)
            assertEquals(if (browser) 1 else 0, offer.inBrowser.size)
            assertIs<DeviceSignIn.State.Waiting>(viewModel.otherDevice.value)
            assertEquals(true, "Sign in with Home Assistant" in portal.page!!.html)
        }
    }

    @Test fun withHomeAssistantSwitchedOffNoScreenAndNoPageOffersIt() = runTest(dispatcher) {
        offersApproval = APPROVAL_FROM_ANOTHER_DEVICE
        offersHomeAssistant = HOME_ASSISTANT_SIGN_IN
        listOf(133, 145).forEach { schema ->
            val viewModel = offering(schema, homeAssistant).viewModel
            assertEquals(ConnectViewModel.WaysUi(SignInOffer(homeAssistantLeftOut = true)), viewModel.ways.value)
            assertEquals(false, viewModel.ways.value.hasButton)
            assertIs<DeviceSignIn.State.Waiting>(viewModel.otherDevice.value)
            assertEquals(false, "Home Assistant" in portal.page!!.html)
        }
    }

    @Test fun aServerWithNothingButHomeAssistantLeavesTheTokenAndSaysWhy() = runTest(dispatcher) {
        offersApproval = APPROVAL_FROM_ANOTHER_DEVICE
        offersHomeAssistant = HOME_ASSISTANT_SIGN_IN
        listOf(true, false).forEach {
            television = it
            val viewModel = offering(145, homeAssistant, passwords = false).viewModel
            assertEquals(listOf(SignInStep.PASSWORD), viewModel.offeredWays.value)
            assertEquals(R.string.sign_in_not_yet, viewModel.ways.value.nothingWorks())
        }
        assertEquals(R.string.sign_in_no_way, offering(145, "", passwords = false).viewModel.ways.value.nothingWorks())
    }

    @Test fun whereAnotherDeviceMayApproveThePageStaysClosed() = runTest(dispatcher) {
        val (viewModel, session, server) = offering(147, homeAssistant, passwords = false)
        assertEquals(DeviceSignIn.State.Off, viewModel.otherDevice.value)
        assertEquals(false, viewModel.ways.value.offer.password)
        viewModel.askForApproval()
        settle()
        assertEquals("ABCD2345", assertIs<ApprovalSignIn.State.Waiting>(viewModel.ways.value.approval).userCode)
        server.replies["auth/device/poll"] = """{"success":true,"status":"approved","access_token":"$GOOD_TOKEN"}"""
        advanceTimeBy(3_000); runCurrent()
        assertIs<SessionState.Ready>(session.state.value)
    }

    @Test fun aTypedSignInAnotherAddressAndBackEndAnApproval() = runTest(dispatcher) {
        val endings = listOf<(ConnectViewModel) -> Unit>(
            { it.signIn() },
            { viewModel -> Snapshot.withMutableSnapshot { viewModel.address.setTextAndPlaceCursorAtEnd("https://other.example.com") } },
            { it.discard() },
            { it.cancelOtherWay() },
        )
        endings.forEach { ends ->
            val (viewModel, _, server) = offering(147, "")
            viewModel.askForApproval()
            settle()
            assertIs<ApprovalSignIn.State.Waiting>(viewModel.ways.value.approval)
            ends(viewModel)
            settle()
            assertEquals(ApprovalSignIn.State.Off, viewModel.ways.value.approval)
            val polls = server.commands.count { it == "auth/device/poll" }
            advanceTimeBy(10_000); runCurrent()
            assertEquals(polls, server.commands.count { it == "auth/device/poll" })
        }
    }

    @Test fun aRefusedApprovalSaysSoAndCanBeAskedForAgain() = runTest(dispatcher) {
        val (viewModel, _, server) = offering(147, "")
        viewModel.askForApproval()
        server.replies["auth/device/poll"] = """{"success":false,"status":"denied"}"""
        advanceTimeBy(3_000); runCurrent()
        assertEquals(SignInStop.REFUSED, viewModel.ways.value.stopped)
        server.replies["auth/device/poll"] = """{"success":false,"status":"pending"}"""
        viewModel.askForApproval()
        settle()
        assertEquals(null, viewModel.ways.value.stopped)
        assertIs<ApprovalSignIn.State.Waiting>(viewModel.ways.value.approval)
    }

    private fun TestScope.handOver(token: String) {
        portal.end(SignInPortal.Outcome.Token(token)); runCurrent()
    }

    @Test fun aGoodHandOverSignsInAndThePageStaysClosed() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        handOver(GOOD_TOKEN)
        advanceTimeBy(1_000); runCurrent()
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals(false, portal.open)
        assertEquals(1, portal.hosts.size)
    }

    @Test fun aHandOverThatFailsInTheBackgroundIsNotRestartedUntilTheAppIsBack() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.authGate = CompletableDeferred()
        handOver("rejected-token")
        assertEquals(true, setup.viewModel.ui.value.signingIn)
        assertEquals(false, portal.open)
        setup.viewModel.setShown(false); runCurrent()
        setup.server.authGate.complete(Unit)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(SignInError.FAILED, setup.viewModel.ui.value.error)
        assertEquals(false, portal.open)
        assertEquals(1, portal.hosts.size)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, portal.hosts.size)

        setup.viewModel.setShown(true); runCurrent()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(setup.viewModel.otherDevice.value).code)
        assertEquals(true, portal.open)
    }

    @Test fun aTypedSignInUnderWayWhenAHandOverArrivesWinsAndThePageNeverReopens() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.loginGate = CompletableDeferred()
        Snapshot.withMutableSnapshot {
            setup.viewModel.username.setTextAndPlaceCursorAtEnd("listener")
            setup.viewModel.password.setTextAndPlaceCursorAtEnd("pw")
        }
        setup.viewModel.signIn()
        handOver(GOOD_TOKEN)
        assertEquals(false, portal.open)
        setup.server.loginGate.complete(Unit)
        advanceTimeBy(1_000); runCurrent()
        assertIs<SessionState.Ready>(setup.session.state.value)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(false, portal.open)
        assertEquals(1, portal.hosts.size)
    }

    @Test fun leavingTheStepDuringAHandOverLeavesThePageClosed() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.authGate = CompletableDeferred()
        handOver("rejected-token")
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("") }
        runCurrent()
        setup.server.authGate.complete(Unit)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(false, portal.open)
        assertEquals(1, portal.hosts.size)
    }

    @Test fun aRejectedHandOverOnTheStepShowsTheErrorAndANewCode() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        handOver("rejected-token")
        advanceTimeBy(1_000); runCurrent()
        assertEquals(SignInError.FAILED, setup.viewModel.ui.value.error)
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(setup.viewModel.otherDevice.value).code)
    }

    @Test fun anErrorForAnAddressCorrectedMeanwhileIsNotShown() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.authGate = CompletableDeferred()
        handOver("rejected-token")
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("https://other.example.com") }
        setup.server.authGate.complete(Unit)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
    }

    private fun TestScope.assertBackedOut(setup: Setup) {
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
        assertIs<SessionState.SignedOut>(setup.session.state.value)
        assertEquals(emptyList(), setup.session.accounts.value)
    }

    @Test fun backDuringATypedSignInCancelsIt() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.loginGate = CompletableDeferred()
        Snapshot.withMutableSnapshot { setup.viewModel.username.setTextAndPlaceCursorAtEnd("listener") }
        setup.viewModel.signIn(); runCurrent()
        assertEquals(true, setup.viewModel.ui.value.signingIn)
        setup.viewModel.discard(); setup.viewModel.setShown(false); runCurrent()
        setup.server.loginGate.complete(Unit)
        assertBackedOut(setup)
        assertEquals(SignInResult.Success, setup.session.signIn("https://music.example.com", "listener", "pw"))
    }

    @Test fun backDuringAHandOverCancelsItAndLaterOnesStillWork() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.authGate = CompletableDeferred()
        handOver(GOOD_TOKEN)
        assertEquals(true, setup.viewModel.ui.value.signingIn)
        setup.viewModel.discard(); setup.viewModel.setShown(false); runCurrent()
        setup.server.authGate.complete(Unit)
        assertBackedOut(setup)
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        setup.viewModel.setShown(true)
        setup.viewModel.connect()
        advanceTimeBy(1_000); runCurrent()
        handOver(GOOD_TOKEN)
        advanceTimeBy(1_000); runCurrent()
        assertIs<SessionState.Ready>(setup.session.state.value)
    }

    @Test fun aHandOverThatArrivesAfterBackIsNotUsedButEnded() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.viewModel.discard()
        handOver(GOOD_TOKEN)
        assertBackedOut(setup)
        assertEquals(listOf("auth/providers", "auth", "auth/logout"), setup.server.commands)
    }

    @Test fun theFieldsFollowTheAccountToSignInToAndDiscardDropsWhatWasTyped() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        handOver(GOOD_TOKEN)
        advanceTimeBy(1_000); runCurrent()
        val account = setup.session.accounts.value.single()
        fun fields() = listOf(setup.viewModel.address, setup.viewModel.username).map { it.text.toString() }
        setup.session.leave(); runCurrent()
        assertEquals(listOf("https://music.example.com", ""), fields())
        setup.session.leave(account.id); runCurrent()
        assertEquals(listOf("https://music.example.com", "listener"), fields())
        Snapshot.withMutableSnapshot { setup.viewModel.username.setTextAndPlaceCursorAtEnd("someone") }
        setup.viewModel.discard()
        assertEquals(listOf("https://music.example.com", "listener"), fields())
    }

    @Test fun aNewCodeIsShownOnlyWhereThePageMayRun() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        portal.end(SignInPortal.Outcome.Expired); runCurrent()
        assertEquals(DeviceSignIn.State.Expired, setup.viewModel.otherDevice.value)
        setup.viewModel.setShown(false); runCurrent()
        setup.viewModel.newCode(); runCurrent()
        assertEquals(false, portal.open)
        setup.viewModel.setShown(true); runCurrent()
        assertEquals(true, portal.open)
        portal.end(SignInPortal.Outcome.Expired); runCurrent()
        setup.viewModel.newCode(); runCurrent()
        assertEquals("CODE0003", assertIs<DeviceSignIn.State.Waiting>(setup.viewModel.otherDevice.value).code)
    }

    private fun ConnectViewModel.step() = path.value.step

    private fun TestScope.connected(address: String = "https://music.example.com", savedState: SavedStateHandle = SavedStateHandle()): Setup = newSetup(savedState).also {
        Snapshot.withMutableSnapshot { it.viewModel.address.setTextAndPlaceCursorAtEnd(address) }
        it.viewModel.setShown(true)
        it.viewModel.connect()
        settle()
    }

    @Test fun nothingListensUntilTheOtherDevicesScreenIsAskedFor() = runTest(dispatcher) {
        television = false
        val viewModel = connected().viewModel
        assertEquals(SignInStep.PASSWORD, viewModel.step())
        assertEquals(listOf(SignInStep.PASSWORD, SignInStep.OTHER_DEVICE), viewModel.offeredWays.value)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(emptyList(), portal.hosts)

        viewModel.signInBy(SignInStep.OTHER_DEVICE); runCurrent()
        assertIs<DeviceSignIn.State.Waiting>(viewModel.otherDevice.value)
        assertEquals(true, portal.open)

        assertEquals(true, viewModel.back()); runCurrent()
        assertEquals(SignInStep.PASSWORD, viewModel.step())
        assertEquals(false, portal.open)
        assertEquals(DeviceSignIn.State.Off, viewModel.otherDevice.value)
    }

    @Test fun onATelevisionThePageClosesWithItsScreen() = runTest(dispatcher) {
        val viewModel = connected().viewModel
        assertEquals(SignInStep.OTHER_DEVICE, viewModel.step())
        assertEquals(true, portal.open)
        viewModel.signInBy(SignInStep.PASSWORD); runCurrent()
        assertEquals(false, portal.open)
        assertEquals(listOf(true, true, false), List(3) { viewModel.back() })
        assertEquals(SignInStep.SERVER, viewModel.step())
        runCurrent()
        assertEquals(false, portal.open)
    }

    @Test fun anotherDeviceIsOfferedOnlyOnAHomeNetwork() = runTest(dispatcher) {
        lan = null
        listOf(true, false).forEach {
            television = it
            val viewModel = connected().viewModel
            assertEquals(SignInStep.PASSWORD, viewModel.step())
            assertEquals(listOf(SignInStep.PASSWORD), viewModel.offeredWays.value)
            lan = "192.0.2.20"
            viewModel.setShown(false); runCurrent()
            viewModel.setShown(true); runCurrent()
            assertEquals(SignInStep.PASSWORD, viewModel.step(), "the screen in use stays")
            assertTrue(SignInStep.OTHER_DEVICE in viewModel.offeredWays.value)
            lan = null
        }
        assertEquals(emptyList(), portal.hosts)
    }

    @Test fun aPageThatCannotBeOpenedGivesWayToThePasswordAndIsNotOfferedAgain() = runTest(dispatcher) {
        portal.refuse = true
        val viewModel = connected().viewModel
        assertEquals(SignInStep.PASSWORD, viewModel.step())
        assertEquals(listOf(SignInStep.PASSWORD), viewModel.offeredWays.value)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, portal.hosts.size)
    }

    @Test fun aServerThatTakesNoPasswordOffersNoScreenForOne() = runTest(dispatcher) {
        hasBrowser = false
        assertEquals(listOf(SignInStep.OTHER_DEVICE), offering(145, homeAssistant, passwords = false).viewModel.offeredWays.value)
    }

    @Test fun anAddressThatIsNoneOrDoesNotAnswerSaysSoOnTheServersScreen() = runTest(dispatcher) {
        assertEquals(SignInError.INVALID_ADDRESS, connected("not an address").viewModel.ui.value.error)
        answers = false
        val viewModel = connected().viewModel
        assertEquals(ConnectViewModel.UiState(error = SignInError.UNREACHABLE), viewModel.ui.value)
        assertEquals(SignInStep.SERVER, viewModel.step())
        answers = true
        viewModel.connect(); runCurrent()
        assertEquals(ConnectViewModel.UiState(connecting = true), viewModel.ui.value)
        settle()
        assertEquals(SignInStep.OTHER_DEVICE, viewModel.step())
    }

    @Test fun anotherAddressEndsTheConnecting() = runTest(dispatcher) {
        val viewModel = newSetup().viewModel
        Snapshot.withMutableSnapshot { viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        viewModel.setShown(true)
        viewModel.connect(); runCurrent()
        Snapshot.withMutableSnapshot { viewModel.address.setTextAndPlaceCursorAtEnd("https://other.example.com") }
        settle()
        assertEquals(ConnectViewModel.UiState(), viewModel.ui.value)
        assertEquals(SignInStep.SERVER, viewModel.step())
    }

    @Test fun aServerWaitingForACertificateIsGoneOnToOnceItHasOne() = runTest(dispatcher) {
        val setup = wantingACertificate()
        setup.viewModel.connect(); settle()
        assertEquals(SignInError.CLIENT_CERTIFICATE, setup.viewModel.ui.value.error)
        setup.server.wantsCertificate = false
        setup.viewModel.certificateChosen("home"); settle(); settle()
        assertEquals(SignInStep.OTHER_DEVICE, setup.viewModel.step())
    }

    @Test fun aKnownAccountGoesStraightToSigningInUnlessItsServerDoesNotAnswer() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        handOver(GOOD_TOKEN); settle()
        setup.viewModel.setShown(false)
        setup.session.leave(); runCurrent()
        setup.viewModel.setShown(true)
        assertEquals(SignInStep.OTHER_DEVICE, setup.viewModel.step())
        answers = false
        localNetwork.answered()
        setup.viewModel.certificateChosen("home"); settle()
        assertEquals(SignInStep.SERVER, setup.viewModel.step())
        assertEquals(SignInError.UNREACHABLE, setup.viewModel.ui.value.error)
    }

    @Test fun aServerWhoseCertificateIsNotTrustedSaysSoUntilItIs() = runTest(dispatcher) {
        val setup = newSetup()
        setup.server.untrusted = true
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        setup.viewModel.setShown(true)
        setup.viewModel.connect(); settle()
        assertEquals(SignInStep.SERVER, setup.viewModel.step())
        assertEquals(SignInError.CERTIFICATE_UNTRUSTED, setup.viewModel.ui.value.error)
        setup.server.untrusted = false
        setup.viewModel.connect(); settle()
        assertEquals(null, setup.viewModel.ui.value.error)
        assertEquals("https://music.example.com", setup.viewModel.server.value?.baseUrl)
    }

    @Test fun goingBackToTheServerForgetsThePasswordAndEndsASignIn() = runTest(dispatcher) {
        television = false
        val setup = connected()
        setup.server.loginGate = CompletableDeferred()
        type(setup, "listener")
        setup.viewModel.signIn(); runCurrent()
        assertEquals(true, setup.viewModel.ui.value.signingIn)
        assertEquals(true, setup.viewModel.back()); runCurrent()
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
        assertEquals("" to "listener", setup.viewModel.password.text.toString() to setup.viewModel.username.text.toString())
        setup.server.loginGate.complete(Unit); settle()
        assertIs<SessionState.SignedOut>(setup.session.state.value)
    }

    private fun TestScope.typeToken(setup: Setup, token: String) {
        setup.viewModel.useToken(true)
        Snapshot.withMutableSnapshot { setup.viewModel.accessToken.setTextAndPlaceCursorAtEnd(token) }
        runCurrent()
        setup.viewModel.signIn(); settle()
    }

    @Test fun anAccessTokenSignsIn() = runTest(dispatcher) {
        television = false
        val setup = connected()
        typeToken(setup, " $GOOD_TOKEN\n")
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals("", setup.viewModel.accessToken.text.toString())
    }

    @Test fun aTokenThatIsNotTakenSaysSoAndStaysToBeCorrected() = runTest(dispatcher) {
        television = false
        val savedState = SavedStateHandle()
        val setup = connected(savedState = savedState)
        typeToken(setup, "wrong-token")
        assertEquals(SignInError.TOKEN_REJECTED, setup.viewModel.ui.value.error)
        assertEquals("wrong-token", setup.viewModel.accessToken.text.toString())
        assertEquals(false, savedState.keys().any { "wrong-token" in savedState.get<Any>(it).toString() })
        assertFalse("auth/logout" in setup.server.commands)
        setup.viewModel.useToken(false); runCurrent()
        assertEquals(ConnectViewModel.UiState() to "", setup.viewModel.ui.value to setup.viewModel.accessToken.text.toString())
    }

    private fun TestScope.signInTyped(setup: Setup) {
        Snapshot.withMutableSnapshot {
            setup.viewModel.username.setTextAndPlaceCursorAtEnd("listener")
            setup.viewModel.password.setTextAndPlaceCursorAtEnd("pw")
        }
        runCurrent()
        setup.viewModel.signIn()
        advanceTimeBy(30_000); runCurrent()
        Snapshot.sendApplyNotifications(); runCurrent()
    }

    @Test fun aFailureThatIsNotAboutThePasswordKeepsIt() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.reachable = false
        signInTyped(setup)
        assertEquals(SignInError.UNREACHABLE, setup.viewModel.ui.value.error)
        assertEquals("pw", setup.viewModel.password.text.toString())
    }

    @Test fun wrongCredentialsClearThePasswordAndKeepTheError() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.loginAccepted = false
        signInTyped(setup)
        assertEquals(SignInError.WRONG_CREDENTIALS, setup.viewModel.ui.value.error)
        assertEquals("", setup.viewModel.password.text.toString())
    }

    @Test fun aPasswordCorrectedDuringTheSignInIsKept() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        setup.server.loginAccepted = false
        setup.server.loginGate = CompletableDeferred()
        Snapshot.withMutableSnapshot { setup.viewModel.password.setTextAndPlaceCursorAtEnd("pw") }
        setup.viewModel.signIn(); runCurrent()
        Snapshot.withMutableSnapshot { setup.viewModel.password.setTextAndPlaceCursorAtEnd("pw2") }
        setup.server.loginGate.complete(Unit)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
        assertEquals("pw2", setup.viewModel.password.text.toString())
    }

    @Test fun aSuccessfulSignInClearsThePassword() = runTest(dispatcher) {
        val setup = waitingOnConnect()
        signInTyped(setup)
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals("", setup.viewModel.password.text.toString())
    }

    private fun TestScope.wantingACertificate(): Setup {
        val setup = newSetup()
        setup.server.wantsCertificate = true
        Snapshot.withMutableSnapshot { setup.viewModel.address.setTextAndPlaceCursorAtEnd("https://music.example.com") }
        setup.viewModel.setShown(true)
        advanceTimeBy(1_000); runCurrent()
        return setup
    }

    @Test fun anAddressThatWantsACertificateSaysSoBeforeAnyoneSignsIn() = runTest(dispatcher) {
        val setup = wantingACertificate()
        assertEquals(SignInError.CLIENT_CERTIFICATE, setup.viewModel.ui.value.error)
        setup.server.wantsCertificate = false
        setup.viewModel.certificateChosen("home")
        advanceTimeBy(1_000); runCurrent()
        assertEquals(ConnectViewModel.UiState(), setup.viewModel.ui.value)
        assertEquals("home", setup.session.certificateFor("music.example.com:443"))
        assertEquals(setOf("auth/providers"), setup.server.commands.toSet())
    }

    @Test fun aSignInRefusedForWantOfACertificateIsMadeAgainWithTheOneChosen() = runTest(dispatcher) {
        val setup = wantingACertificate()
        type(setup, "listener")
        setup.viewModel.signIn(); runCurrent()
        assertEquals(SignInError.CLIENT_CERTIFICATE, setup.viewModel.ui.value.error)
        setup.server.wantsCertificate = false
        setup.viewModel.certificateChosen("home"); runCurrent()
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals("home", setup.session.accounts.value.single().clientCertificate)
    }

    private fun ConnectViewModel.addressAndUsername() = listOf(address, username).map { it.text.toString() }

    private fun TestScope.type(setup: Setup, username: String) {
        Snapshot.withMutableSnapshot {
            setup.viewModel.username.setTextAndPlaceCursorAtEnd(username)
            setup.viewModel.password.setTextAndPlaceCursorAtEnd("pw-typed")
        }
        runCurrent()
    }

    @Test fun theTypedAddressAndUsernameComeBackButNeverThePassword() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        type(waitingOnConnect(savedState), "listener")
        assertEquals(false, savedState.keys().any { "pw-typed" in savedState.get<Any>(it).toString() })
        val restored = newSetup(savedState).viewModel
        assertEquals(listOf("https://music.example.com", "listener"), restored.addressAndUsername())
        assertEquals("", restored.password.text.toString())
    }

    @Test fun nothingComesBackAfterDiscardOrASuccessfulSignIn() = runTest(dispatcher) {
        val discarded = SavedStateHandle()
        waitingOnConnect(discarded).also { type(it, "listener") }.viewModel.discard()
        Snapshot.sendApplyNotifications(); runCurrent()
        assertEquals(listOf("", ""), newSetup(discarded).viewModel.addressAndUsername())

        val signedIn = SavedStateHandle()
        signInTyped(waitingOnConnect(signedIn))
        assertEquals(listOf("", ""), newSetup(signedIn).viewModel.addressAndUsername())
    }

    @Test fun whatWasTypedForOneAccountIsNotPutOverAnother() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        type(waitingOnConnect(savedState), "someone")
        val store = SettingsSessionStore(MapSettings())
        val session = newSetup(store = store).session
        assertEquals(SignInResult.Success, session.signIn("https://other.example.com", "listener", "pw"))
        session.signOut(); runCurrent()
        assertEquals(listOf("https://other.example.com", "listener"), newSetup(savedState, store).viewModel.addressAndUsername())
    }
}
