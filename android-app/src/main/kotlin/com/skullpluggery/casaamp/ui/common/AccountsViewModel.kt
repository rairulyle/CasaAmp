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
        val failure: Failure? = null,
    ) {
        val busy: Boolean get() = switchingTo != null
        /* The account whose server refused the last switch for want of a certificate. */
        val certificateWantedBy: Account? get() = failure
            ?.takeIf { it.error == SignInError.CLIENT_CERTIFICATE && !busy }
            ?.let { failed -> accounts.firstOrNull { it.id == failed.accountId } }
        val severalServers: Boolean get() = accounts.distinctBy { it.baseUrl }.size > 1

        /* Sign out removes the account in use. */
        val removable: List<Account> get() = accounts.filterNot { it.active }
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

    /* The account whose session ended for the sign-in screen, to go back to when nobody signed in there. */
    private var leftForSignIn: String? = null

    /* The account whose session, when it starts again, goes on where it was left: on the picker, over Settings. */
    private var backOnPickerWith: String? = null

    init {
        viewModelScope.launch { session.accounts.filter { it.isEmpty() }.collect { _signingIn.value = true } }
        viewModelScope.launch {
            session.state.filter { it is SessionState.Ready }.collect {
                _signingIn.value = false
                leftForSignIn = null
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

    /** `alias` was chosen for the server of an account that could not be switched to without one. */
    fun certificateChosen(accountId: String, alias: String) {
        viewModelScope.launch {
            val account = ui.value.accounts.firstOrNull { it.id == accountId }?.takeUnless { ui.value.busy } ?: return@launch
            session.chooseCertificate(account.baseUrl, alias)
            switchTo(accountId, leaving = accountInUse())
        }
    }

    fun add() {
        if (ui.value.busy) return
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
        val account = leftForSignIn ?: return
        leftForSignIn = null
        switchTo(account, leaving = account)
    }

    /* Whether the session that starts now is of the account that was left for the sign-in screen or for a switch that failed. */
    fun takeReturnToPicker(): Boolean = (backOnPickerWith != null && backOnPickerWith == session.accountId).also { backOnPickerWith = null }

    fun remove(accountId: String) {
        if (ui.value.busy) return
        viewModelScope.launch { session.remove(accountId) }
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
        leftForSignIn = accountInUse()
        backOnPickerWith = null
        progress.value = Ui()
        adding = accountId == null
        viewModelScope.launch {
            session.leave(accountId)
            _signingIn.value = true
        }
    }
}
