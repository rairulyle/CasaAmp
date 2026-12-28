package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PlayingPath(val stream: PlayingStream, val local: LocalStage?, val path: AudioPath)

/* What really plays through the selected speaker, and the path it takes there; on this device only once its own
   stage is known, so another speaker's description is never shown for it. */
class PlayingAudio(
    stream: Flow<PlayingStream?>,
    ownSelected: Flow<Boolean>,
    stage: Flow<LocalStage?>,
    providers: Flow<ProviderNames>,
    players: Flow<List<Player>>,
    scope: CoroutineScope,
) {
    val now: StateFlow<PlayingPath?> = combine(stream, ownSelected, stage, providers, players) { playing, own, local, names, all ->
        if (playing == null || (own && local == null)) return@combine null
        val shown = local.takeIf { own }
        audioPathOf(playing.details, playing.speakerId, playing.leaderId, shown, names, all.firstOrNull { it.playerId == playing.speakerId })
            ?.let { PlayingPath(playing, shown, it) }
    }.stateIn(scope, SharingStarted.Eagerly, null)
}
