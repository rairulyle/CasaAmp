package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.audio.qualityLineOf
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.playback.LocalSpeaker
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private class AudioView(val line: QualityLine?, val path: AudioPath?)

/* What really plays through the selected speaker, and the path it takes there; on this device only once its own
   stage is known, so another speaker's description is never shown for it. */
class AudioPathViewModel(
    stream: StateFlow<PlayingStream?>,
    ownSelected: StateFlow<Boolean>,
    stage: StateFlow<LocalStage?>,
    providers: StateFlow<ProviderNames>,
) : ViewModel() {
    constructor(speaker: SelectedSpeaker, localSpeaker: LocalSpeaker, providers: ProvidersRepository) :
        this(speaker.playingStream, speaker.isOwnSelected, localSpeaker.stage, providers.names)

    private val view: StateFlow<AudioView> = combine(stream, ownSelected, stage, providers) { playing, own, local, names ->
        if (playing == null || (own && local == null)) {
            AudioView(null, null)
        } else {
            val shown = local.takeIf { own }
            AudioView(
                qualityLineOf(playing.details, playing.speakerId, playing.leaderId, shown, names),
                audioPathOf(playing.details, playing.speakerId, playing.leaderId, shown, names),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AudioView(null, null))

    val line: StateFlow<QualityLine?> = view.map { it.line }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val path: StateFlow<AudioPath?> = view.map { it.path }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
