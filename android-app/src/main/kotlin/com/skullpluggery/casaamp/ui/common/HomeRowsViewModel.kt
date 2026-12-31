package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.HomeRowChoice
import com.skullpluggery.casaamp.core.library.HomeRows
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/* The rows as they are chosen now, whether the user has arranged them, and whether the last change was not saved. */
data class HomeRowsUi(val rows: Loadable<List<HomeRowChoice>> = Loadable.Loading, val arranged: Boolean = false, val notSaved: Boolean = false)

class HomeRowsViewModel(private val homeRows: HomeRows) : ViewModel() {
    private val unreadable = MutableStateFlow(false)
    private val notSaved = MutableStateFlow(false)

    val ui: StateFlow<HomeRowsUi> = combine(homeRows.choices.onStart<List<HomeRowChoice>?> { emit(null) }, homeRows.isArranged, unreadable, notSaved) { rows, arranged, unreadable, notSaved ->
        HomeRowsUi(if (rows != null) Loadable.Ready(rows) else if (unreadable) Loadable.Failed else Loadable.Loading, arranged, notSaved)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeRowsUi())

    /* A server before 2.11 does not tell of a layout that was changed elsewhere. */
    fun read() {
        notSaved.value = false
        unreadable.value = false
        viewModelScope.launch { unreadable.value = attempt { homeRows.read() } == null }
    }

    fun show(id: String, shown: Boolean) = change { homeRows.show(id, shown) }

    fun reorder(ids: List<String>) = change { homeRows.reorder(ids) }

    fun rename(id: String, title: String) = change { homeRows.rename(id, title) }

    fun reset() = change { homeRows.reset() }

    private fun change(change: suspend () -> Boolean) {
        notSaved.value = false
        viewModelScope.launch { if (!change()) notSaved.value = true }
    }
}
