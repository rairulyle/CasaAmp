package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ConnectViewModel(private val session: MaSession) : ViewModel() {
    data class UiState(val signingIn: Boolean = false, val error: SignInError? = null)

    private val prefill = (session.state.value as? SessionState.SignedOut)?.prefill

    val address = TextFieldState(prefill?.baseUrl.orEmpty())
    val username = TextFieldState(prefill?.username.orEmpty())
    val password = TextFieldState()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /* The texts as they stood once a sign-in cleared the password: that clear is not an edit by
       the user and must not hide the error the sign-in may already have reported. */
    private var submitted: List<String>? = null

    init {
        viewModelScope.launch {
            snapshotFlow { listOf(address, username, password).map { it.text.toString() } }
                .drop(1)
                .filter { it != submitted }
                .collect { _ui.update { it.copy(error = null) } }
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
