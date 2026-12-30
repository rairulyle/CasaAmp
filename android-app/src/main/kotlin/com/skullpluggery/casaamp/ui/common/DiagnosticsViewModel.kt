package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsReport
import com.skullpluggery.casaamp.diagnostics.AskedFacts
import com.skullpluggery.casaamp.diagnostics.WindowFacts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/* The report is taken once per visit, so what is read is what is copied, shared and pasted. */
class DiagnosticsViewModel(
    private val ask: suspend () -> AskedFacts,
    private val take: (WindowFacts, AskedFacts) -> DiagnosticsReport,
    private val reported: () -> Unit,
) : ViewModel() {
    private val _report = MutableStateFlow<DiagnosticsReport?>(null)
    val report: StateFlow<DiagnosticsReport?> = _report.asStateFlow()

    private val _includeTitles = MutableStateFlow(false)
    val includeTitles: StateFlow<Boolean> = _includeTitles.asStateFlow()

    private var taking: Job? = null

    fun open(window: WindowFacts) {
        if (taking == null) taking = viewModelScope.launch { _report.value = take(window, ask()) }
    }

    /** The next visit takes a report anew: for a page whose model outlives it. */
    fun forget() {
        taking?.cancel()
        taking = null
        _report.value = null
        _includeTitles.value = false
    }

    fun toggleTitles() = _includeTitles.update { !it }

    fun left() = reported()
}
