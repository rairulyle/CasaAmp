package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.core.party.PartyRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class PartyViewModel(party: PartyRepository) : ViewModel() {
    val offered: StateFlow<Boolean> = party.offered
    val code: StateFlow<PartyCode> = party.code.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), PartyCode.Loading)
}
