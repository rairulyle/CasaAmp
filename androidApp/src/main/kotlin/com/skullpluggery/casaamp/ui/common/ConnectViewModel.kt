package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ConnectViewModel(
    private val session: MaSession,
    serverSource: ServerSource,
    confirmServer: suspend (DiscoveredServer) -> Boolean,
) : ViewModel() {
    data class UiState(val signingIn: Boolean = false, val error: SignInError? = null)

    val address = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val picker = ServerPickerState(serverSource, confirmServer, viewModelScope)
    val servers: StateFlow<ServerPickerState.Ui> = picker.ui

    fun findServers() = picker.refresh()

    /* The texts as the app itself last set them, by clearing the password or filling in the prefill:
       those are not edits by the user and must not hide the error a sign-in may already have reported. */
    private var submitted: List<String>? = null

    init {
        applyPrefill()
        viewModelScope.launch {
            session.state
                .map { it is SessionState.SignedOut }
                .distinctUntilChanged()
                .drop(1)
                .filter { it }
                .collect { applyPrefill() }
        }
        viewModelScope.launch {
            snapshotFlow { listOf(address, username, password).map { it.text.toString() } }
                .drop(1)
                .filter { it != submitted }
                .collect { _ui.update { it.copy(error = null) } }
        }
    }

    private fun applyPrefill() {
        val prefill = (session.state.value as? SessionState.SignedOut)?.prefill
        val texts = listOf(prefill?.baseUrl.orEmpty(), prefill?.username.orEmpty(), "")
        submitted = texts
        Snapshot.withMutableSnapshot {
            listOf(address, username, password).zip(texts).forEach { (field, text) -> field.setTextAndPlaceCursorAtEnd(text) }
        }
    }

    fun signIn() {
        if (_ui.value.signingIn) return
        val addressInput = address.text.toString()
        val usernameInput = username.text.toString()
        val passwordInput = password.text.toString()
        password.clearText()
        submitted = listOf(addressInput, usernameInput, "")
        _ui.value = UiState(signingIn = true)
        viewModelScope.launch {
            val result = session.signIn(addressInput, usernameInput, passwordInput)
            _ui.value = UiState(error = (result as? SignInResult.Failed)?.error?.takeUnless { it == SignInError.BUSY })
        }
    }
}
