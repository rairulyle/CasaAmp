package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/* A track and the quality it plays in, null while that is not known: never of two different tracks. */
data class PlayingTrack(val now: PlayingNow, val path: PlayingPath?) {
    val track: NowPlaying get() = now.track
    val quality: QualityLine? get() = path?.path?.line
}

data class PlayingPath(val stream: PlayingStream, val local: LocalStage?, val path: AudioPath)

/* What really plays through the selected speaker, and the path it takes there; on this device only once its own
   stage is known, so another speaker's description is never shown for it. */
class PlayingAudio(
    playing: Flow<PlayingNow?>,
    ownSelected: Flow<Boolean>,
    stage: Flow<LocalStage?>,
    providers: Flow<ProviderNames>,
    players: Flow<List<Player>>,
    scope: CoroutineScope,
) {
    val track: StateFlow<PlayingTrack?> = combine(playing, ownSelected, stage, providers, players) { now, own, local, names, all ->
        now?.let { PlayingTrack(it, it.stream?.let { stream -> pathOf(stream, own, local, names, all) }) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val now: StateFlow<PlayingPath?> = track.map { it?.path }.stateIn(scope, SharingStarted.Eagerly, null)

    private fun pathOf(stream: PlayingStream, own: Boolean, local: LocalStage?, names: ProviderNames, all: List<Player>): PlayingPath? {
        if (own && local == null) return null
        val shown = local.takeIf { own }
        return audioPathOf(stream.details, stream.speakerId, stream.leaderId, shown, names, all.firstOrNull { it.playerId == stream.speakerId })
            ?.let { PlayingPath(stream, shown, it) }
    }
}
