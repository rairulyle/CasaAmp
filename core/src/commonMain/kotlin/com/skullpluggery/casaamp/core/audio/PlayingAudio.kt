package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.OutputDetails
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
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

/* A track and the quality it plays in, null while that is not known: never of two different tracks. */
data class PlayingTrack(val now: PlayingNow, val path: PlayingPath?) {
    val track: NowPlaying get() = now.track
    val quality: QualityLine? get() = path?.path?.line
}

data class PlayingPath(val stream: PlayingStream, val local: LocalStage?, val path: AudioPath)

/* What a delivery is made for: while all of it stays the same, what was sent last is what will be sent again. */
private data class Sending(
    val speakerId: String,
    val leaderId: String,
    val queueId: String,
    val uri: String?,
    val provider: String,
    val format: AudioFormat?,
    val asked: SpeakerRequest?,
)

private fun sendingOf(stream: PlayingStream, local: LocalStage?) =
    Sending(stream.speakerId, stream.leaderId, stream.queueId, stream.item?.uri, stream.details.provider, stream.details.audioFormat, local?.asked)

private class Sent(val sending: Sending, val output: OutputDetails)

private class Heard(val track: PlayingTrack?, val sent: Sent?)

/* What really plays through the selected speaker, and the path it takes there; on this device only once its own
   stage is known, so another speaker's description is never shown for it. The server describes what it sends only
   while it sends it, and a speaker that cannot pause is stopped instead, so what was sent last is kept for the line until
   the track or the speaker changes. */
class PlayingAudio(
    playing: Flow<PlayingNow?>,
    ownSelected: Flow<Boolean>,
    stage: Flow<LocalStage?>,
    providers: Flow<ProviderNames>,
    players: Flow<List<Player>>,
    scope: CoroutineScope,
) {
    val track: StateFlow<PlayingTrack?> = combine(playing, ownSelected, stage, providers, players) { now, own, local, names, all ->
        { last: Sent? -> heard(now, own, local, names, all, last) }
    }.runningFold(Heard(null, null)) { before, next -> next(before.sent) }.map { it.track }.stateIn(scope, SharingStarted.Eagerly, null)

    val now: StateFlow<PlayingPath?> = track.map { it?.path }.stateIn(scope, SharingStarted.Eagerly, null)

    private fun heard(now: PlayingNow?, own: Boolean, local: LocalStage?, names: ProviderNames, all: List<Player>, last: Sent?): Heard {
        val stream = now?.stream
        if (stream == null || own && local == null) return Heard(now?.let { PlayingTrack(it, path = null) }, last)
        val shown = local.takeIf { own }
        val sending = sendingOf(stream, shown)
        val sent = outputFor(stream.details.audioProcessing, stream.speakerId, stream.leaderId, shown)?.let { Sent(sending, it) } ?: last
        val speaker = all.firstOrNull { it.playerId == stream.speakerId }
        val path = audioPathOf(stream.details, stream.speakerId, stream.leaderId, shown, names, speaker, sent?.output?.takeIf { sent.sending == sending })
        return Heard(PlayingTrack(now, path?.let { PlayingPath(stream, shown, it) }), sent)
    }
}
