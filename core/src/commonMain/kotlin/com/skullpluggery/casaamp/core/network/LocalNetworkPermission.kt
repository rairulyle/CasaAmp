package com.skullpluggery.casaamp.core.network

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private const val REFUSED_KEY = "local_network_refused"

enum class LocalNetworkAccess { NOT_NEEDED, GRANTED, MISSING }

/** What a press on "allow" leads to: once refused, only the app's page in the system's settings can still help. */
enum class LocalNetworkFix { NOTHING, EXPLANATION, SETTINGS }

/** Whether the system lets the app onto the local network, and when to ask for it: the reason first, by itself once at most. */
class LocalNetworkPermission(private val settings: Settings, private val read: () -> LocalNetworkAccess) {
    data class State(val access: LocalNetworkAccess, val explaining: Boolean = false)

    private val _state = MutableStateFlow(State(read()))
    val state: StateFlow<State> = _state.asStateFlow()

    /** Each time it turns from missing to allowed. */
    val allowed: Flow<Unit> = state.map { it.access != LocalNetworkAccess.MISSING }.distinctUntilChanged().drop(1).filter { it }.map {}

    val missing: Boolean get() = read() == LocalNetworkAccess.MISSING

    private val refused get() = settings.getBoolean(REFUSED_KEY, false)
    private var wasPutAway = false

    init {
        refresh()
    }

    /** Something the user is after cannot go on without it. */
    fun needed() {
        refresh()
        if (missing && !refused && !wasPutAway) explain()
    }

    /** The user wants to allow it. */
    fun fix(): LocalNetworkFix {
        refresh()
        return when {
            !missing -> LocalNetworkFix.NOTHING
            refused -> LocalNetworkFix.SETTINGS
            else -> LocalNetworkFix.EXPLANATION.also { explain() }
        }
    }

    fun putAway() {
        wasPutAway = true
        _state.update { it.copy(explaining = false) }
    }

    /** The system asks now. */
    fun asked() = _state.update { it.copy(explaining = false) }

    fun answered() {
        if (missing) settings.putBoolean(REFUSED_KEY, true)
        refresh()
    }

    /** The user can change it at any time in the system's settings. */
    fun refresh() {
        val access = read()
        if (access != LocalNetworkAccess.MISSING) settings.remove(REFUSED_KEY)
        _state.update { State(access, explaining = it.explaining && access == LocalNetworkAccess.MISSING) }
    }

    private fun explain() = _state.update { it.copy(explaining = true) }
}
