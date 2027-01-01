package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsWatch
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerCheck
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.server.checkedServers
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.BrowserSignIn
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.SignInPath
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.core.session.SignInStop
import com.skullpluggery.casaamp.core.session.signInWays
import com.skullpluggery.casaamp.signin.DeviceSignIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TYPED = "typed"
private const val PAST_SERVER = "past_server"

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModel(
    private val session: MaSession,
    serverSource: ServerSource,
    confirmServer: suspend (DiscoveredServer) -> Boolean,
    serverInfo: suspend (baseUrl: String) -> ServerInfo?,
    newDeviceSignIn: (CoroutineScope) -> DeviceSignIn,
    newBrowserSignIn: (CoroutineScope) -> BrowserSignIn,
    private val calls: SignInCalls,
    private val television: Boolean,
    private val hasBrowser: Boolean,
    private val browserCanKeepNothing: () -> Boolean,
    private val deviceName: String,
    private val savedState: SavedStateHandle,
    private val localNetwork: LocalNetworkPermission,
    private val watch: DiagnosticsWatch? = null,
) : ViewModel() {
    private val deviceSignIn = newDeviceSignIn(viewModelScope)
    private val browserSignIn = newBrowserSignIn(viewModelScope)
    private val approvalSignIn = ApprovalSignIn(calls, viewModelScope, ::end)

    data class UiState(val signingIn: Boolean = false, val connecting: Boolean = false, val error: SignInError? = null)

    val address = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()
    val accessToken = TextFieldState()

    private val _byToken = MutableStateFlow(false)

    /** Whether an access token takes the place of a username and a password. */
    val byToken: StateFlow<Boolean> = _byToken.asStateFlow()

    private val _ui = MutableStateFlow(UiState())
    private val picker = ServerPickerState(serverSource, confirmServer, viewModelScope, localNetwork)
    val servers: StateFlow<ServerPickerState.Ui> = picker.ui

    fun findServers() = picker.refresh()

    /** On a visit with an address filled in nobody is looking for a server, and that one may not need the local network. */
    fun arrived() {
        if (address.text.isEmpty()) localNetwork.needed()
    }

    private val shown = MutableStateFlow(false)

    private val rechecks = MutableStateFlow(0)

    private val check = snapshotFlow { address.text.toString() }
        .checkedServers(serverInfo, again = rechecks)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerCheck())
    private val checked = check.map { it.server }

    /** The server to sign in to, once it answers. */
    val server: StateFlow<CheckedServer?> = checked.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /* That the address wants a certificate, or the local network, is known before anyone signs in, and is needed for the
       other ways to sign in too: they show only once the server answers. */
    val ui: StateFlow<UiState> = combine(_ui, check) { ui, check ->
        val refusal = when {
            check.certificateWanted -> SignInError.CLIENT_CERTIFICATE
            check.localNetworkWanted -> SignInError.LOCAL_NETWORK
            else -> null
        }
        if (refusal != null && !ui.signingIn && ui.error == null) ui.copy(error = refusal) else ui
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _ui.value)

    val otherDevice: StateFlow<DeviceSignIn.State> = deviceSignIn.state

    private data class Offered(val server: CheckedServer, val offer: SignInOffer)

    private var lastOffered: Offered? = null

    /* Asked again each time the screen is shown: an administrator may have changed it since. */
    private val offered: StateFlow<Offered?> = combine(checked, shown, ::Pair).distinctUntilChanged()
        .transformLatest { (server, isShown) ->
            val known = lastOffered?.takeIf { it.server == server }
            if (known == null) emit(null)
            if (server != null && isShown) emit(Offered(server, calls.offer(server) ?: known?.offer ?: SignInOffer()).also { lastOffered = it })
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _path = MutableStateFlow(SignInPath())
    val path: StateFlow<SignInPath> = _path.asStateFlow()

    /* Asked anew with each of these; a network that goes meanwhile is noticed as the page opens. */
    private val pageOpens: StateFlow<Boolean> = combine(shown, _path, offered, deviceSignIn.state) { _, _, _, _ -> deviceSignIn.canOpen() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, deviceSignIn.canOpen())

    private data class Choice(val offered: Offered?, val ways: List<SignInStep>)

    private val choice: StateFlow<Choice> = combine(offered, pageOpens, ::choiceOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, choiceOf(null, pageOpens.value))

    private fun choiceOf(offered: Offered?, pageOpens: Boolean): Choice {
        val offer = offered?.offer ?: SignInOffer()
        return Choice(offered, signInWays(television, here = offer.without(hasBrowser), otherDevice = pageOpens && offer.wantsPage))
    }

    /** The ways to sign in that work, the one to offer first before the other. */
    val offeredWays: StateFlow<List<SignInStep>> = choice.map { it.ways }.stateIn(viewModelScope, SharingStarted.Eagerly, choice.value.ways)

    /** The ways to sign in besides another device's own page. `noWay` when the server has none that works here. */
    data class WaysUi(
        val offer: SignInOffer = SignInOffer(),
        val browser: BrowserSignIn.State = BrowserSignIn.State.Off,
        val approval: ApprovalSignIn.State = ApprovalSignIn.State.Off,
        val noWay: Boolean = false,
        val browserKeepsSignIn: Boolean = false,
    ) {
        val stopped: SignInStop?
            get() = (browser as? BrowserSignIn.State.Stopped)?.why ?: (approval as? ApprovalSignIn.State.Stopped)?.why
    }

    val ways: StateFlow<WaysUi> = combine(choice, browserSignIn.state, approvalSignIn.state) { (offered, ways), browser, approval ->
        val here = offered?.offer?.without(hasBrowser) ?: SignInOffer()
        val keepsSignIn = (browser as? BrowserSignIn.State.Waiting)?.bringsToken == true && !browserCanKeepNothing()
        WaysUi(here, browser, approval, noWay = here.isEmpty && SignInStep.OTHER_DEVICE !in ways, browserKeepsSignIn = keepsSignIn)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, WaysUi())

    /** The page to open in this device's browser, each once. */
    val pages: Flow<BrowserSignIn.State.Waiting> = browserSignIn.state.filterIsInstance<BrowserSignIn.State.Waiting>()
        .buffer(Channel.CONFLATED).produceIn(viewModelScope).receiveAsFlow()

    private var browserMethod = SignInMethod.OTHER_BROWSER

    fun signInWith(method: BrowserMethod) {
        val server = readyForAnotherWay() ?: return
        browserMethod = if (method.isHomeAssistant) SignInMethod.HOME_ASSISTANT else SignInMethod.OTHER_BROWSER
        watch?.begun(browserMethod, server.baseUrl)
        browserSignIn.start(server, method)
    }

    fun askForApproval() {
        val server = readyForAnotherWay() ?: return
        watch?.begun(SignInMethod.APPROVAL, server.baseUrl)
        approvalSignIn.start(server)
    }

    /** Ends what `signInWith` or `askForApproval` began, or takes back what it said. */
    fun cancelOtherWay() {
        browserSignIn.cancel()
        approvalSignIn.cancel()
    }

    private fun readyForAnotherWay(): CheckedServer? {
        if (_ui.value.signingIn) return null
        cancelOtherWay()
        _ui.value = UiState()
        return offered.value?.server
    }

    /** Goes on to sign in once the server at the address on screen answers. */
    fun connect() {
        connecting?.cancel()
        submitted = texts()
        val baseUrl = ServerAddress.parse(address.text.toString())?.baseUrl
        _ui.value = if (baseUrl == null) UiState(error = SignInError.INVALID_ADDRESS) else UiState(connecting = true)
        if (baseUrl == null) return
        connecting = viewModelScope.launch {
            if (check.value.server?.baseUrl != baseUrl) {
                rechecks.update { it + 1 }
                check.first { it.checking }
            }
            val answer = check.first { !it.checking && it.server.let { server -> server == null || server.baseUrl == baseUrl } }
            val ways = answer.server?.let { server -> choice.first { it.offered?.server == server }.ways }
            _ui.value = UiState(error = answer.problem)
            if (ways != null) _path.update { it.at(ways) }
            if (answer.localNetworkWanted) localNetwork.needed()
        }
    }

    private val ServerCheck.problem: SignInError?
        get() = when {
            server != null -> null
            certificateWanted -> SignInError.CLIENT_CERTIFICATE
            localNetworkWanted -> SignInError.LOCAL_NETWORK
            certificateUntrusted -> SignInError.CERTIFICATE_UNTRUSTED
            tooOld -> SignInError.SERVER_TOO_OLD
            else -> SignInError.UNREACHABLE
        }

    fun signInBy(way: SignInStep) = go(_path.value.to(way))

    /** Whether there was a screen to go back to. */
    fun back(): Boolean = _path.value.back()?.let(::go) != null

    private fun go(next: SignInPath) {
        stop()
        /* Another server must not be given it. */
        if (next.step == SignInStep.SERVER) forgetSecrets()
        _path.value = next
    }

    fun useToken(instead: Boolean) {
        stop()
        forgetSecrets()
        _byToken.value = instead
    }

    private fun forgetSecrets() = listOf(password, accessToken).forEach { it.clearText() }

    private fun stop() {
        cancelOtherWay()
        connecting?.cancel()
        signInJob?.cancel()
        _ui.value = UiState()
    }

    private val renewals = MutableStateFlow(0)
    private val pageShown = combine(shown, _path) { isShown, path -> isShown && path.step == SignInStep.OTHER_DEVICE }

    /** Whether Connect is on screen with the app in front. */
    fun setShown(isShown: Boolean) {
        if (isShown) backedOut = false
        shown.value = isShown
    }

    /** Asks for a new code; it is shown only where the page may run at all. */
    fun newCode() {
        renewals.update { it + 1 }
    }

    /* The texts a sign-in was last started with, or the app itself last set by filling in the prefill: those are not
       edits by the user and must not hide the error a sign-in may already have reported. */
    private var submitted: List<String>? = null

    private var prefilled = listOf("", "")

    private var connecting: Job? = null
    private var signInJob: Job? = null
    private var backedOut = false

    init {
        applyPrefill()
        restoreTyped()
        viewModelScope.launch { snapshotFlow { addressAndUsername() }.collect(::saveTyped) }
        viewModelScope.launch {
            session.state.drop(1).filter { it is SessionState.SignedOut }.collect { applyPrefill() }
        }
        viewModelScope.launch { offeredWays.collect { ways -> _path.update { it.within(ways) } } }
        viewModelScope.launch { _path.collect { savedState[PAST_SERVER] = it.step != SignInStep.SERVER } }
        viewModelScope.launch {
            var asking = false
            check.collect { answer ->
                if (asking && !answer.checking) settled(answer)
                asking = answer.checking
            }
        }
        /* The one place that decides whether the sign-in page may run: its screen shown for a checked server, the app in
           front, signed out and no sign-in under way. Every start, a retry after a failed hand-over included,
           comes from here, and the page stops the moment the answer turns to no. */
        viewModelScope.launch {
            combine(offered, pageShown, session.state.map { it is SessionState.SignedOut }, _ui.map { it.signingIn }, renewals) {
                    offered, isShown, signedOut, signingIn, renewal ->
                offered.takeIf { isShown && signedOut && !signingIn && it?.offer?.wantsPage == true } to renewal
            }.distinctUntilChanged().collect { (offered, _) ->
                if (offered == null) deviceSignIn.stop() else deviceSignIn.start(offered.server, deviceName, offered.offer)
            }
        }
        mapOf<Flow<Handover>, () -> SignInMethod>(
            deviceSignIn.tokens to { SignInMethod.ANOTHER_DEVICE },
            browserSignIn.tokens to { browserMethod },
            approvalSignIn.tokens to { SignInMethod.APPROVAL },
        ).forEach { (tokens, method) -> viewModelScope.launch { tokens.collect { signInWith(it, method()) } } }
        viewModelScope.launch { ways.map { it.stopped }.distinctUntilChanged().filterNotNull().collect { watch?.stopped(it.name) } }
        viewModelScope.launch { offered.map { it?.server }.distinctUntilChanged().drop(1).collect { cancelOtherWay() } }
        viewModelScope.launch {
            localNetwork.allowed.collect {
                rechecks.update { it + 1 }
                newCode()
                if (_ui.value.error == SignInError.LOCAL_NETWORK) again()
            }
        }
        viewModelScope.launch {
            snapshotFlow { texts() }
                .drop(1)
                .filter { it != submitted }
                .collect {
                    connecting?.cancel()
                    _ui.update { it.copy(connecting = false, error = null) }
                }
        }
    }

    /** Going back to the accounts ends a running sign-in and drops what was typed, so the next visit starts from
     *  its own prefill. */
    fun discard() {
        backedOut = true
        stop()
        applyPrefill()
    }

    private fun applyPrefill() {
        val prefill = (session.state.value as? SessionState.SignedOut)?.prefill
        val texts = listOf(prefill?.baseUrl.orEmpty(), prefill?.username.orEmpty(), "", "")
        _byToken.value = false
        submitted = texts
        prefilled = texts.take(2)
        fill(texts)
        _path.value = startPath(past = texts.first().isNotEmpty())
    }

    /* The server of a known account was chosen long ago. */
    private fun startPath(past: Boolean) = SignInPath().let { if (past) it.at(choiceOf(null, deviceSignIn.canOpen()).ways) else it }

    /* An address that was passed over, as its account's server or as the one of the last time, and turns out not to answer. */
    private fun settled(answer: ServerCheck) {
        if (answer.server != null || _ui.value.signingIn || _path.value.step == SignInStep.SERVER) return
        go(SignInPath())
        _ui.value = UiState(error = answer.problem)
    }

    /* Restored only over the prefill it was typed over: the screen may come back for another account. */
    private fun restoreTyped() {
        val (over, typed) = savedState.get<ArrayList<String>>(TYPED)?.chunked(2) ?: return
        if (over != prefilled) return
        fill(typed)
        _path.value = startPath(past = savedState.get<Boolean>(PAST_SERVER) == true)
    }

    /* Never a password or a token: saved state is written to disk. */
    private fun saveTyped(typed: List<String>) {
        if (typed == prefilled) savedState.remove<ArrayList<String>>(TYPED) else savedState[TYPED] = ArrayList(prefilled + typed)
    }

    private fun addressAndUsername() = listOf(address, username).map { it.text.toString() }

    private fun fill(texts: List<String>) = Snapshot.withMutableSnapshot {
        fields.zip(texts).forEach { (field, text) -> field.setTextAndPlaceCursorAtEnd(text) }
    }

    fun signIn() {
        if (_ui.value.signingIn) return
        val addressInput = address.text.toString()
        val usernameInput = username.text.toString()
        val passwordInput = password.text.toString()
        val token = accessToken.text.trim().toString().takeIf { _byToken.value }
        val server = check.value.server
        cancelOtherWay()
        runSignIn {
            when {
                token == null -> session.signIn(addressInput, usernameInput, passwordInput)
                server == null -> SignInResult.Failed(SignInError.UNREACHABLE)
                else -> session.signInWithToken(server.baseUrl, server.serverId, token, SignInMethod.ACCESS_TOKEN)
            }
        }
    }

    /** The address on screen as it is connected to. */
    val baseUrl: String get() = ServerAddress.parse(address.text.toString())?.baseUrl.orEmpty()

    private fun again() = if (password.text.isEmpty() && accessToken.text.isEmpty()) connect() else signIn()

    /** `alias` was chosen for the address on screen; a sign-in that failed for want of it is made again. */
    fun certificateChosen(alias: String) {
        viewModelScope.launch {
            session.chooseCertificate(address.text.toString(), alias)
            rechecks.update { it + 1 }
            if (_ui.value.error == SignInError.CLIENT_CERTIFICATE) again()
        }
    }

    /* Where the server itself has another device approve the sign-in, that takes the page's place. */
    private val SignInOffer.wantsPage get() = !approval && !isEmpty

    private fun end(unused: Handover) = session.discardToken(unused.server.baseUrl, unused.server.serverId, unused.token)

    private suspend fun signInWith(handover: Handover, method: SignInMethod) {
        val (baseUrl, _, serverId) = handover.server
        if (_ui.value.signingIn || backedOut || !handover.isWanted || (method == SignInMethod.ANOTHER_DEVICE && _path.value.step != SignInStep.OTHER_DEVICE)) return end(handover)
        runSignIn { session.signInWithToken(baseUrl, serverId, handover.token, method) }.join()
    }

    private val fields get() = listOf(address, username, password, accessToken)

    private fun texts() = fields.map { it.text.toString() }

    private fun runSignIn(signIn: suspend () -> SignInResult): Job {
        _ui.value = UiState(signingIn = true)
        submitted = texts()
        return viewModelScope.launch {
            val error = (signIn() as? SignInResult.Failed)?.error
            val edited = texts() != submitted
            if (error == null) savedState.remove<ArrayList<String>>(TYPED)
            if (error == null) accessToken.clearText()
            if (error == null || (error == SignInError.WRONG_CREDENTIALS && !edited)) {
                password.clearText()
                submitted = texts()
            }
            if (error == SignInError.LOCAL_NETWORK) localNetwork.needed()
            /* An error for texts the user has changed since would stand under the corrected ones. */
            _ui.value = UiState(error = error?.takeUnless { it == SignInError.BUSY || edited })
        }.also { signInJob = it }
    }
}
