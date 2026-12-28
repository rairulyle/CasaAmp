package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.diagnostics.LogLine
import com.skullpluggery.casaamp.core.diagnostics.RoundTrip
import com.skullpluggery.casaamp.core.diagnostics.roundTripOf
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class DiagnosticsViewModel(
    session: StateFlow<SessionState>,
    roundTrips: StateFlow<List<Double>>,
    useAsSpeaker: StateFlow<Boolean>,
    output: StateFlow<OutputFormat?>,
    val log: StateFlow<List<LogLine>>,
) : ViewModel() {
    data class Facts(val session: SessionState, val roundTrip: RoundTrip?, val useAsSpeaker: Boolean, val output: OutputFormat?)

    val facts: StateFlow<Facts> = combine(session, roundTrips, useAsSpeaker, output) { state, samples, speaker, out ->
        Facts(state, roundTripOf(samples), speaker, out)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Facts(session.value, roundTripOf(roundTrips.value), useAsSpeaker.value, output.value))
}
