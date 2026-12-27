package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AccountsViewModel(private val session: MaSession) : ViewModel() {
    data class Failure(val accountId: String, val error: SignInError)

    data class Ui(
        val accounts: List<Account> = emptyList(),
        val switchingTo: String? = null,
        val removing: String? = null,
        val failure: Failure? = null,
    ) {
        /* A removed account is off the list before its server has answered, and nothing waits for that answer. */
        val busy: Boolean get() = switchingTo != null || accounts.any { it.id == removing }
    }

    private val progress = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = combine(session.accounts, progress) { accounts, now -> now.copy(accounts = accounts) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Ui(session.accounts.value))

    /* While signed out: the sign-in screen rather than the picker. It stays through a failed sign-in, which can
       leave its account listed. */
    private val _signingIn = MutableStateFlow(session.accounts.value.isEmpty())
    val signingIn: StateFlow<Boolean> = _signingIn.asStateFlow()

    /* Whether the sign-in screen is for another account, rather than one that was signed out. */
    var adding = false
        private set

    /* The account whose session ended for Add account, to go back to when nothing was added. */
    private var leftForAdding: String? = null

    /* The account whose session, when it starts again, goes on where it was left: on the picker, over Settings. */
    private var backOnPickerWith: String? = null

    init {
        viewModelScope.launch { session.accounts.filter { it.isEmpty() }.collect { _signingIn.value = true } }
        viewModelScope.launch {
            session.state.filter { it is SessionState.Ready }.collect {
                _signingIn.value = false
                leftForAdding = null
            }
        }
    }

    fun pick(accountId: String, onInUse: () -> Unit) {
        val account = ui.value.accounts.firstOrNull { it.id == accountId }
        when {
            account == null || ui.value.busy -> Unit
            account.active && session.state.value !is SessionState.SignedOut -> onInUse()
            !account.signedIn -> signIn(accountId)
            else -> switchTo(accountId, leaving = accountInUse())
        }
    }

    fun add() {
        if (ui.value.busy) return
        leftForAdding = accountInUse()
        signIn(accountId = null)
    }

    private fun accountInUse(): String? = session.accountId.takeIf { session.state.value !is SessionState.SignedOut }

    /** The picker opened from Settings was closed: the next visit starts afresh, on the account in use. */
    fun closed() {
        backOnPickerWith = null
        progress.update { it.copy(failure = null) }
    }

    fun backToAccounts() {
        _signingIn.value = false
        val account = leftForAdding ?: return
        leftForAdding = null
        switchTo(account, leaving = account)
    }

    /* Whether the session that starts now is of the account that was left for Add account or for a switch that failed. */
    fun takeReturnToPicker(): Boolean = (backOnPickerWith != null && backOnPickerWith == session.accountId).also { backOnPickerWith = null }

    fun remove(accountId: String) {
        if (ui.value.busy) return
        progress.value = Ui(removing = accountId)
        viewModelScope.launch {
            try {
                session.remove(accountId)
            } finally {
                progress.update { if (it.removing == accountId) it.copy(removing = null) else it }
            }
        }
    }

    private fun switchTo(accountId: String, leaving: String?) {
        backOnPickerWith = leaving
        progress.value = Ui(switchingTo = accountId)
        viewModelScope.launch {
            val result = session.use(accountId) { error, returningTo ->
                progress.value = Ui(switchingTo = returningTo, failure = Failure(accountId, error))
            }
            progress.value = Ui(failure = (result as? SignInResult.Failed)?.let { Failure(accountId, it.error) })
        }
    }

    private fun signIn(accountId: String?) {
        backOnPickerWith = null
        progress.value = Ui()
        adding = accountId == null
        viewModelScope.launch {
            session.leave(accountId)
            _signingIn.value = true
        }
    }
}
