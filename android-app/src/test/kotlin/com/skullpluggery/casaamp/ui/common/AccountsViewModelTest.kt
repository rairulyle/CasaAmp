package com.skullpluggery.casaamp.ui.common

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.Prefill
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.StoredAccounts
import com.skullpluggery.casaamp.core.session.StoredSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val URL = "https://music.example.com"
private val dev = StoredSession(URL, "dev", "tok-1", "srv")
private val guest = StoredSession(URL, "guest", "tok-2", "srv")
private val away = StoredSession("https://other.example.com", "dev", "tok-3", "srv-2")

/* Answers every call with "authenticated". */
private class HomeSocket : MaSocket {
    private val frames = Channel<String>(Channel.UNLIMITED).apply { trySend("""{"server_id":"srv","server_version":"2.10.16","schema_version":65}""") }
    override val incoming = frames.receiveAsFlow()

    override suspend fun send(text: String) {
        val id = Json.parseToJsonElement(text).jsonObject.getValue("message_id")
        frames.send("""{"message_id":$id,"result":{"authenticated":true}}""")
    }

    override suspend fun close() {
        frames.close()
    }
}

private val onlyHomeAnswers = MaSocketFactory { url -> if ("music.example.com" in url) HomeSocket() else error("unreachable") }

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Setup(val viewModel: AccountsViewModel, val session: MaSession)

    private fun TestScope.setup(
        vararg sessions: StoredSession,
        autoSignIn: Boolean = false,
        sockets: MaSocketFactory = MaSocketFactory { error("unreachable") },
    ): Setup {
        val store = SettingsSessionStore(MapSettings()).apply { save(StoredAccounts(sessions.toList(), sessions.firstOrNull()?.id)) }
        val session = MaSession(MaClient(sockets, backgroundScope), store, "CasaAmp test", backgroundScope)
        session.start(autoSignIn)
        return Setup(AccountsViewModel(session), session).also { runCurrent() }
    }

    @Test fun signInShowsOnlyWithoutAccounts() = runTest(dispatcher) {
        assertEquals(true, setup().viewModel.signingIn.value)
        assertEquals(false, setup(dev).viewModel.signingIn.value)
    }

    @Test fun pickingTheAccountInUseClosesThePicker() = runTest(dispatcher) {
        val setup = setup(dev, guest, autoSignIn = true)
        var closed = 0
        setup.viewModel.pick(dev.id) { closed++ }
        runCurrent()
        assertEquals(1, closed)
        assertIs<SessionState.Connecting>(setup.session.state.value)
    }

    @Test fun aSwitchShowsTheAccountBusyThenWhyItFailed() = runTest(dispatcher) {
        val viewModel = setup(dev, guest).viewModel
        viewModel.pick(guest.id) { error("not in use") }
        runCurrent()
        assertEquals(guest.id, viewModel.ui.value.switchingTo)
        viewModel.remove(dev.id); runCurrent()
        assertEquals(2, viewModel.ui.value.accounts.size)
        advanceTimeBy(10_001); runCurrent()
        assertEquals(null, viewModel.ui.value.switchingTo)
        assertEquals(AccountsViewModel.Failure(guest.id, SignInError.UNREACHABLE), viewModel.ui.value.failure)
        assertEquals(false, viewModel.signingIn.value)
    }

    @Test fun aFailedSwitchLandsOnThePickerOfTheAccountThatWasInUse() = runTest(dispatcher) {
        val setup = setup(dev, away, autoSignIn = true, sockets = onlyHomeAnswers)
        assertIs<SessionState.Ready>(setup.session.state.value)
        setup.viewModel.pick(away.id) { error("not in use") }
        advanceTimeBy(10_001); runCurrent()
        assertEquals(dev.id, setup.session.accountId)
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals(AccountsViewModel.Failure(away.id, SignInError.UNREACHABLE), setup.viewModel.ui.value.failure)
        assertEquals(false, setup.viewModel.ui.value.busy)
        assertEquals(true, setup.viewModel.takeReturnToPicker())
    }

    @Test fun whileItReturnsThePickerSaysWhyAndWhereTo() = runTest(dispatcher) {
        var opened = 0
        val setup = setup(dev, away, autoSignIn = true, sockets = { if (opened++ == 0) HomeSocket() else error("unreachable") })
        setup.viewModel.pick(away.id) { error("not in use") }
        advanceTimeBy(10_001); runCurrent()
        assertEquals(dev.id, setup.viewModel.ui.value.switchingTo)
        assertEquals(AccountsViewModel.Failure(away.id, SignInError.UNREACHABLE), setup.viewModel.ui.value.failure)
        advanceTimeBy(10_001); runCurrent()
        assertEquals(false, setup.viewModel.ui.value.busy)
        assertEquals(away.id, setup.viewModel.ui.value.failure?.accountId)
    }

    @Test fun aSwitchRefusedForWantOfACertificateIsMadeAgainWithTheOneChosen() = runTest(dispatcher) {
        lateinit var session: MaSession
        val setup = setup(dev, guest.copy(baseUrl = "https://other.example.com"), sockets = { url ->
            if ("other" in url && session.certificateFor("other.example.com:443") != "home") throw ClientCertificateRequiredException()
            HomeSocket()
        })
        session = setup.session
        setup.viewModel.pick(guest.id) { error("not in use") }; runCurrent()
        assertEquals(guest.id, setup.viewModel.ui.value.certificateWantedBy?.id)
        setup.viewModel.certificateChosen(guest.id, "home"); runCurrent()
        assertEquals(null, setup.viewModel.ui.value.certificateWantedBy)
        assertEquals(guest.id, session.accountId)
        assertIs<SessionState.Ready>(session.state.value)
    }

    @Test fun aSwitchThatWorksOpensHome() = runTest(dispatcher) {
        val setup = setup(dev, guest, autoSignIn = true, sockets = onlyHomeAnswers)
        setup.viewModel.pick(guest.id) { error("not in use") }
        runCurrent()
        assertEquals(guest.id, setup.session.accountId)
        assertEquals(null, setup.viewModel.ui.value.failure)
        assertEquals(false, setup.viewModel.takeReturnToPicker())
    }

    @Test fun closingThePickerForgetsWhyASwitchFailed() = runTest(dispatcher) {
        val viewModel = setup(dev, guest).viewModel
        viewModel.pick(guest.id) { error("not in use") }
        advanceTimeBy(10_001); runCurrent()
        assertEquals(guest.id, viewModel.ui.value.failure?.accountId)
        viewModel.closed(); runCurrent()
        assertEquals(null, viewModel.ui.value.failure)
    }

    @Test fun pickingASignedOutAccountOpensSignInFilledInForIt() = runTest(dispatcher) {
        val setup = setup(dev, guest.copy(token = null))
        setup.viewModel.pick(guest.id) { error("not in use") }
        runCurrent()
        assertEquals(true, setup.viewModel.signingIn.value)
        assertEquals(SessionState.SignedOut(Prefill(URL, "guest")), setup.session.state.value)
        setup.viewModel.backToAccounts()
        assertEquals(false, setup.viewModel.signingIn.value)
    }

    @Test fun addingAnAccountLeavesTheRunningSession() = runTest(dispatcher) {
        val setup = setup(dev, autoSignIn = true)
        setup.viewModel.add(); runCurrent()
        assertEquals(true, setup.viewModel.signingIn.value)
        assertEquals(SessionState.SignedOut(Prefill(URL, "")), setup.session.state.value)
        assertEquals(true, setup.viewModel.ui.value.accounts.single().signedIn)
    }

    @Test fun leavingAddAccountGoesBackToTheAccountAndThePicker() = runTest(dispatcher) {
        val setup = setup(dev, guest, autoSignIn = true)
        setup.viewModel.add(); runCurrent()
        assertEquals(false, setup.viewModel.takeReturnToPicker())
        setup.viewModel.backToAccounts(); runCurrent()
        assertEquals(false, setup.viewModel.signingIn.value)
        assertEquals(dev.id, setup.viewModel.ui.value.switchingTo)
        assertEquals(true, setup.viewModel.takeReturnToPicker())
        assertEquals(false, setup.viewModel.takeReturnToPicker())
    }

    @Test fun leavingSignInForASignedOutAccountGoesBackToTheAccountAndThePicker() = runTest(dispatcher) {
        val setup = setup(dev, guest.copy(token = null), autoSignIn = true, sockets = onlyHomeAnswers)
        setup.viewModel.pick(guest.id) { error("not in use") }
        runCurrent()
        assertEquals(true, setup.viewModel.signingIn.value)
        assertEquals(SessionState.SignedOut(Prefill(URL, "guest")), setup.session.state.value)
        setup.viewModel.backToAccounts(); runCurrent()
        assertEquals(false, setup.viewModel.signingIn.value)
        assertEquals(dev.id, setup.session.accountId)
        assertIs<SessionState.Ready>(setup.session.state.value)
        assertEquals(true, setup.viewModel.takeReturnToPicker())
    }

    @Test fun leavingAddAccountOpenedWhileSignedOutSwitchesToNoAccount() = runTest(dispatcher) {
        val viewModel = setup(dev, guest).viewModel
        viewModel.add(); runCurrent()
        viewModel.backToAccounts(); runCurrent()
        assertEquals(null, viewModel.ui.value.switchingTo)
        assertEquals(false, viewModel.takeReturnToPicker())
    }

    @Test fun onlyAccountsNotInUseAreOfferedForRemoval() = runTest(dispatcher) {
        val setup = setup(dev, guest, away, autoSignIn = true, sockets = onlyHomeAnswers)
        assertEquals(listOf(guest.id, away.id), setup.viewModel.ui.value.removable.map { it.id })
        setup.viewModel.pick(guest.id) { error("not in use") }
        runCurrent()
        assertEquals(listOf(dev.id, away.id), setup.viewModel.ui.value.removable.map { it.id })
    }

    @Test fun removingAnotherAccountKeepsTheRunningSession() = runTest(dispatcher) {
        val setup = setup(dev, guest, autoSignIn = true, sockets = onlyHomeAnswers)
        setup.viewModel.remove(guest.id); runCurrent()
        assertEquals(listOf(dev.id), setup.viewModel.ui.value.accounts.map { it.id })
        assertEquals(emptyList(), setup.viewModel.ui.value.removable)
        assertEquals(dev.id, setup.session.accountId)
        assertIs<SessionState.Ready>(setup.session.state.value)
    }

    @Test fun removingTheLastAccountOpensSignIn() = runTest(dispatcher) {
        val viewModel = setup(dev).viewModel
        viewModel.remove(dev.id); runCurrent()
        assertEquals(true, viewModel.signingIn.value)
    }
}
