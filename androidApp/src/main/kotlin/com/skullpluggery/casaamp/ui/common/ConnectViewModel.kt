package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ConnectViewModel(private val session: MaSession) : ViewModel() {
    data class UiState(
        val address: String = "",
        val username: String = "",
        val password: String = "",
        val signingIn: Boolean = false,
        val error: SignInError? = null,
    )

    private val _ui = MutableStateFlow(
        (session.state.value as? SessionState.SignedOut)?.prefill
            ?.let { UiState(address = it.baseUrl, username = it.username) }
            ?: UiState(),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    fun onAddressChange(value: String) = _ui.update { it.copy(address = value, error = null) }

    fun onUsernameChange(value: String) = _ui.update { it.copy(username = value, error = null) }

    fun onPasswordChange(value: String) = _ui.update { it.copy(password = value, error = null) }

    fun signIn() {
        val form = _ui.value
        if (form.signingIn) return
        _ui.value = form.copy(signingIn = true, error = null)
        viewModelScope.launch {
            val result = session.signIn(form.address, form.username, form.password)
            _ui.update {
                it.copy(signingIn = false, password = "", error = (result as? SignInResult.Failed)?.error)
            }
        }
    }
}
