package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PlayingTrack
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.matchingHelps
import com.skullpluggery.casaamp.core.audio.pathFixesOf
import com.skullpluggery.casaamp.core.model.Player
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class AudioPathViewModel(
    val playing: StateFlow<PlayingTrack?>,
    players: StateFlow<List<Player>>,
    scopes: StateFlow<Set<String>?>,
    matchOutput: StateFlow<Boolean>,
    streamFormat: StateFlow<StreamFormat>,
) : ViewModel() {
    val path: StateFlow<AudioPath?> = playing.map { it?.path?.path }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val fixes: StateFlow<Map<NotBitPerfectReason, PathFix>> = combine(playing, players, scopes, matchOutput, streamFormat) { now, all, granted, match, format ->
        now?.path?.let { pathFixesOf(it.path.reasons, it.stream, all, granted, matchingHelps(it.local?.output, match, format)) }.orEmpty()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
}
