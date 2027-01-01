package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/* The selected speaker as the system's media controls see it, while it is not this device that plays. */
enum class OtherSpeaker { NONE, SILENT, PLAYING }

/* Never on a television: it has no notifications, and the volume keys of its remote would go on moving the other speaker under
   every app. `neededHere` while the controls are this device's own: it plays, or a car or an assistant asked for it. What a server said
   before the connection to it was lost counts for nothing: a speaker is not taken to play on for ever. */
fun otherSpeakerOf(
    television: Boolean,
    switchedOn: Boolean,
    neededHere: Boolean,
    selectedPlaysHere: Boolean,
    live: Boolean,
    now: NowPlaying?,
): OtherSpeaker = when {
    television || !switchedOn || neededHere || selectedPlaysHere -> OtherSpeaker.NONE
    live && now?.isPlaying == true -> OtherSpeaker.PLAYING
    else -> OtherSpeaker.SILENT
}

/* `isStale` where the connection was lost, so nobody knows whether it still plays. */
data class Controlled(val isOther: Boolean, val now: PlayingNow?, val isStale: Boolean = false)

/* What the system's media controls show and steer: this device, or another speaker while `controlsOther`. */
class SystemControls(private val speaker: SelectedSpeaker, controlsOther: StateFlow<Boolean>, scope: CoroutineScope) {
    val current: StateFlow<Controlled> = combine(controlsOther, speaker.ownPlayingNow, speaker.playingNow, speaker.live, ::controlledOf)
        .stateIn(scope, SharingStarted.Eagerly, controlledOf(controlsOther.value, speaker.ownPlayingNow.value, speaker.playingNow.value, speaker.live.value))

    val nowPlaying: StateFlow<NowPlaying?> = current.map { it.now?.track }
        .stateIn(scope, SharingStarted.Eagerly, current.value.now?.track)

    private val isOther: Boolean get() = current.value.isOther

    fun position(of: Controlled): Double = if (of.isOther) speaker.position(of.now) else speaker.ownPosition(of.now)

    suspend fun play() = if (isOther) speaker.playSelected() else speaker.playOwn()

    suspend fun pause() {
        if (isOther) speaker.pauseSelected() else speaker.pauseOwn()
    }

    suspend fun next() = if (isOther) speaker.next() else speaker.nextOwn()

    suspend fun previous() = if (isOther) speaker.previous() else speaker.previousOwn()

    suspend fun skip(seconds: Int) = if (isOther) speaker.skip(seconds) else speaker.skipOwn(seconds)

    suspend fun seek(position: Int) = if (isOther) speaker.seek(position) else speaker.seekOwn(position)
}

private fun controlledOf(isOther: Boolean, own: PlayingNow?, selected: PlayingNow?, live: Boolean): Controlled =
    if (isOther) Controlled(isOther = true, selected, isStale = !live) else Controlled(isOther = false, own)
