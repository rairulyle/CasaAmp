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
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerCheck
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.server.checkedServers
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.signin.Handover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TYPED = "typed"

class ConnectViewModel(
    private val session: MaSession,
    serverSource: ServerSource,
    confirmServer: suspend (DiscoveredServer) -> Boolean,
    serverInfo: suspend (baseUrl: String) -> ServerInfo?,
    newDeviceSignIn: (CoroutineScope) -> DeviceSignIn,
    private val deviceName: String,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val deviceSignIn = newDeviceSignIn(viewModelScope)

    data class UiState(val signingIn: Boolean = false, val error: SignInError? = null)

    val address = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()

    private val _ui = MutableStateFlow(UiState())
    private val picker = ServerPickerState(serverSource, confirmServer, viewModelScope)
    val servers: StateFlow<ServerPickerState.Ui> = picker.ui

    fun findServers() = picker.refresh()

    private val shown = MutableStateFlow(false)

    private val rechecks = MutableStateFlow(0)

    private val check = snapshotFlow { address.text.toString() }
        .checkedServers(serverInfo, again = rechecks)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerCheck())
    private val checked = check.map { it.server }

    /* That the address wants a certificate is known before anyone signs in, and is needed for the other device's sign-in too. */
    val ui: StateFlow<UiState> = combine(_ui, check) { ui, check ->
        if (check.certificateWanted && !ui.signingIn && ui.error == null) ui.copy(error = SignInError.CLIENT_CERTIFICATE) else ui
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _ui.value)

    /** `visible` keeps the block's place through the moments the page is off: between two codes, during a sign-in, and
     *  while a changed address is checked. */
    data class OtherDeviceUi(val visible: Boolean = false, val state: DeviceSignIn.State = DeviceSignIn.State.Off)

    val otherDevice: StateFlow<OtherDeviceUi> = combine(check, deviceSignIn.state, ::Pair)
        .scan(OtherDeviceUi()) { previous, (check, state) ->
            val kept = previous.visible && (check.checking || check.server != null)
            val visible = when (state) {
                is DeviceSignIn.State.Waiting, DeviceSignIn.State.Expired, DeviceSignIn.State.Received -> check.server != null || kept
                DeviceSignIn.State.Unavailable -> false
                DeviceSignIn.State.Off -> kept
            }
            OtherDeviceUi(visible, state)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, OtherDeviceUi())

    private val renewals = MutableStateFlow(0)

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

    init {
        applyPrefill()
        restoreTyped()
        viewModelScope.launch { snapshotFlow { addressAndUsername() }.collect(::saveTyped) }
        viewModelScope.launch {
            session.state.drop(1).filter { it is SessionState.SignedOut }.collect { applyPrefill() }
        }
        /* The one place that decides whether the sign-in page may run: a checked server on Connect, the app in
           front, signed out and no sign-in under way. Every start, a retry after a failed hand-over included,
           comes from here, and the page stops the moment the answer turns to no. */
        viewModelScope.launch {
            combine(checked, shown, session.state.map { it is SessionState.SignedOut }, _ui.map { it.signingIn }, renewals) {
                    server, isShown, signedOut, signingIn, renewal ->
                server.takeIf { isShown && signedOut && !signingIn } to renewal
            }.distinctUntilChanged().collect { (server, _) ->
                if (server == null) deviceSignIn.stop() else deviceSignIn.start(server, deviceName)
            }
        }
        viewModelScope.launch { deviceSignIn.tokens.collect(::signInWith) }
        viewModelScope.launch {
            snapshotFlow { texts() }
                .drop(1)
                .filter { it != submitted }
                .collect { _ui.update { it.copy(error = null) } }
        }
    }

    private var signInJob: Job? = null
    private var backedOut = false

    /** Going back to the accounts ends a running sign-in and drops what was typed, so the next visit starts from
     *  its own prefill. */
    fun discard() {
        backedOut = true
        signInJob?.cancel()
        applyPrefill()
        _ui.value = UiState()
    }

    private fun applyPrefill() {
        val prefill = (session.state.value as? SessionState.SignedOut)?.prefill
        val texts = listOf(prefill?.baseUrl.orEmpty(), prefill?.username.orEmpty(), "")
        submitted = texts
        prefilled = texts.take(2)
        fill(texts)
    }

    /* Restored only over the prefill it was typed over: the screen may come back for another account. */
    private fun restoreTyped() {
        val (over, typed) = savedState.get<ArrayList<String>>(TYPED)?.chunked(2) ?: return
        if (over == prefilled) fill(typed)
    }

    /* Never the password: saved state is written to disk. */
    private fun saveTyped(typed: List<String>) {
        if (typed == prefilled) savedState.remove<ArrayList<String>>(TYPED) else savedState[TYPED] = ArrayList(prefilled + typed)
    }

    private fun addressAndUsername() = listOf(address, username).map { it.text.toString() }

    private fun fill(texts: List<String>) = Snapshot.withMutableSnapshot {
        listOf(address, username, password).zip(texts).forEach { (field, text) -> field.setTextAndPlaceCursorAtEnd(text) }
    }

    fun signIn() {
        if (_ui.value.signingIn) return
        val addressInput = address.text.toString()
        val usernameInput = username.text.toString()
        val passwordInput = password.text.toString()
        runSignIn { session.signIn(addressInput, usernameInput, passwordInput) }
    }

    /** The address on screen as it is connected to. */
    val baseUrl: String get() = ServerAddress.parse(address.text.toString())?.baseUrl.orEmpty()

    /** `alias` was chosen for the address on screen; a sign-in that failed for want of it is made again. */
    fun certificateChosen(alias: String) {
        viewModelScope.launch {
            session.chooseCertificate(address.text.toString(), alias)
            rechecks.update { it + 1 }
            if (_ui.value.error == SignInError.CLIENT_CERTIFICATE) signIn()
        }
    }

    private suspend fun signInWith(handover: Handover) {
        val (baseUrl, _, serverId) = handover.server
        if (_ui.value.signingIn || backedOut) return session.discardToken(baseUrl, serverId, handover.token)
        runSignIn { session.signInWithToken(baseUrl, serverId, handover.token) }.join()
    }

    private fun texts() = listOf(address, username, password).map { it.text.toString() }

    private fun runSignIn(signIn: suspend () -> SignInResult): Job {
        _ui.value = UiState(signingIn = true)
        submitted = texts()
        return viewModelScope.launch {
            val error = (signIn() as? SignInResult.Failed)?.error
            val edited = texts() != submitted
            if (error == null) savedState.remove<ArrayList<String>>(TYPED)
            if (error == null || (error == SignInError.WRONG_CREDENTIALS && !edited)) {
                password.clearText()
                submitted = texts()
            }
            /* An error for texts the user has changed since would stand under the corrected ones. */
            _ui.value = UiState(error = error?.takeUnless { it == SignInError.BUSY || edited })
        }.also { signInJob = it }
    }
}
