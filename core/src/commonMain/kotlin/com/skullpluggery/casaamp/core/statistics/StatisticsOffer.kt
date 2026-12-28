package com.skullpluggery.casaamp.core.statistics

import com.skullpluggery.casaamp.core.library.VERSION_2_11
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.isAtLeast

/* Server 2.11 is the first with the statistics commands. While the app reconnects, the server it was on counts; null
   before the first connection. */
internal val SessionState.offersStatistics: Boolean?
    get() = when (this) {
        is SessionState.Ready -> server
        is SessionState.Connecting -> server
        is SessionState.SignedOut -> null
    }?.isAtLeast(VERSION_2_11)

/* Until the server is known, what it offered this account last time, so the app starts in the shape it had. */
fun AccountPreferences.offersStatistics(state: SessionState, accountId: String): Boolean =
    state.offersStatistics ?: of(accountId).offeredStatistics

/* A connection counts only for its own account: the accounts and the state can change one after the other. */
fun AccountPreferences.rememberStatistics(state: SessionState, accounts: List<Account>) {
    if (state !is SessionState.Ready) return
    val account = accounts.firstOrNull { it.active && it.baseUrl == state.baseUrl && it.username == state.username } ?: return
    update(account.id) { it.copy(offeredStatistics = state.offersStatistics == true) }
}
