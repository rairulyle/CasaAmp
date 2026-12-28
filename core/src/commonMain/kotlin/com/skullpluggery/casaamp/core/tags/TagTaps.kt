package com.skullpluggery.casaamp.core.tags

import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val connectionWait = 15.seconds

/* A tap can start the app, and its speakers, this device's own one last, are then still on their way. */
private val speakersWait = 10.seconds
private val speakersCheck = 100.milliseconds

enum class TapResult { PLAYING, MOVED, RESUMED, KEPT, NOTHING_TO_RESUME, SPEAKER_MISSING, NO_SPEAKER, UNREADABLE }

data class TapOutcome(val result: TapResult, val speaker: String? = null)

/* A tapped tag, from the platform that read it to the screen that shows what came of it. */
class TagTaps(
    private val session: MaSession,
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val speaker: SelectedSpeaker,
) {
    private val taps = Channel<PlayTag?>(Channel.CONFLATED)

    /** Each tap goes to one collector, once; null is a tag that cannot be read. */
    val tapped: Flow<PlayTag?> = taps.receiveAsFlow()

    fun tap(text: String) {
        taps.trySend(decodePlayTag(text))
    }

    /** Null when nobody is signed in: the tap is then forgotten, not kept for the sign-in. */
    suspend fun act(tag: PlayTag?): TapOutcome? {
        val state = withTimeoutOrNull(connectionWait) { session.state.first { it !is SessionState.Connecting } } ?: throw NotConnectedException()
        if (state !is SessionState.Ready) return null
        if (tag == null) return TapOutcome(TapResult.UNREADABLE)
        withTimeoutOrNull(speakersWait) { while (!speakersKnown(tag, state.seq)) delay(speakersCheck) }
        val action = tapAction(tag, tag.speaker?.let(speaker::tapSpeaker), speaker.selected.value?.let { speaker.tapSpeaker(it.playerId) })
        return when (action) {
            is TapAction.Play -> done(TapResult.PLAYING, action.speakerId, tag.volume) { speaker.playMedia(listOf(action.item), PlayOption.REPLACE, on = it) }
            is TapAction.Move -> done(TapResult.MOVED, action.speakerId, tag.volume) { speaker.moveQueueTo(it) }
            is TapAction.Resume -> done(TapResult.RESUMED, action.speakerId, tag.volume) { speaker.playSpeaker(it) }
            is TapAction.Keep -> done(TapResult.KEPT, action.speakerId, tag.volume) {}
            is TapAction.NothingToResume -> done(TapResult.NOTHING_TO_RESUME, action.speakerId, volume = null) {}
            TapAction.SpeakerMissing -> TapOutcome(TapResult.SPEAKER_MISSING)
            TapAction.NoSpeaker -> TapOutcome(TapResult.NO_SPEAKER)
        }
    }

    private fun speakersKnown(tag: PlayTag, connection: Int): Boolean {
        if (!speaker.speakersLoaded.value || queues.readOn.value != connection) return false
        val wanted = tag.speaker ?: return !speaker.waitingForOwn.value
        return wanted != speaker.ownPlayerId.value || speaker.tapSpeaker(wanted) != null
    }

    /* The volume goes first, so the music does not start at a louder one; a speaker that has none to set still plays. */
    private suspend fun done(result: TapResult, speakerId: String, volume: Int?, act: suspend (speakerId: String) -> Unit): TapOutcome {
        val player = players.players.value.firstOrNull { it.playerId == speakerId }
        if (volume != null && player?.volumeLevel != null) attempt { players.setVolume(speakerId, volume) }
        act(speakerId)
        speaker.select(speakerId)
        return TapOutcome(result, player?.name)
    }
}
