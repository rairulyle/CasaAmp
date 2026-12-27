package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathFixes
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.audio.matchingHelps
import com.skullpluggery.casaamp.core.audio.pathFixesOf
import com.skullpluggery.casaamp.core.audio.qualityLineOf
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.playback.LocalSpeaker
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private class AudioView(val line: QualityLine? = null, val path: AudioPath? = null, val fixes: Map<NotBitPerfectReason, PathFix> = emptyMap())

private class FixInputs(val players: List<Player>, val scopes: Set<String>?, val matchOutput: Boolean)

/* What really plays through the selected speaker, and the path it takes there; on this device only once its own
   stage is known, so another speaker's description is never shown for it. */
class AudioPathViewModel(
    stream: StateFlow<PlayingStream?>,
    ownSelected: StateFlow<Boolean>,
    stage: StateFlow<LocalStage?>,
    providers: StateFlow<ProviderNames>,
    players: StateFlow<List<Player>>,
    scopes: StateFlow<Set<String>?>,
    matchOutput: StateFlow<Boolean>,
) : ViewModel() {
    constructor(
        speaker: SelectedSpeaker,
        localSpeaker: LocalSpeaker,
        providers: ProvidersRepository,
        players: PlayersRepository,
        fixes: PathFixes,
        preferences: Preferences,
    ) : this(speaker.playingStream, speaker.isOwnSelected, localSpeaker.stage, providers.names, players.players, fixes.scopes, preferences.matchOutput)

    private val fixInputs = combine(players, scopes, matchOutput, ::FixInputs)

    private val view: StateFlow<AudioView> = combine(stream, ownSelected, stage, providers, fixInputs) { playing, own, local, names, inputs ->
        if (playing == null || (own && local == null)) {
            AudioView()
        } else {
            val shown = local.takeIf { own }
            val path = audioPathOf(playing.details, playing.speakerId, playing.leaderId, shown, names, inputs.players.firstOrNull { it.playerId == playing.speakerId })
            AudioView(
                qualityLineOf(playing.details, playing.speakerId, playing.leaderId, shown, names),
                path,
                pathFixesOf(path?.reasons.orEmpty(), playing, inputs.players, inputs.scopes, matchingHelps(shown?.output, inputs.matchOutput)),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AudioView())

    val line: StateFlow<QualityLine?> = view.map { it.line }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val path: StateFlow<AudioPath?> = view.map { it.path }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val fixes: StateFlow<Map<NotBitPerfectReason, PathFix>> = view.map { it.fixes }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
}
