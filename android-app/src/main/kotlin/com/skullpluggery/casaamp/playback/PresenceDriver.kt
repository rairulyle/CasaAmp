package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.playback.OtherSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/* Audio can reach playing just after the app leaves the front, before media3 has published its promotion. */
private const val PROMOTION_WAIT_MS = 2_000L

/* A pause can fail while the control connection is away, and the music would go on unprotected. */
internal const val PAUSE_RETRY_MS = 5_000L
internal const val PAUSE_TRIES = 12

private val log = playbackLog("Presence")

private val absent = Presence(wanted = false, serviceRunning = false)

private data class Flags(val foreground: Boolean, val playing: Boolean, val asked: Boolean, val other: OtherSpeaker)

/* `controlsOther` begins only in front, where the service may still come to the foreground: what starts to play elsewhere
   while the app is away has its controls the next time it is opened. */
private data class Inputs(val flags: Flags, val backgroundedAt: Long, val stoppedAt: Long?, val otherStoppedAt: Long?, val controlsOther: Boolean) {
    fun own(time: Long) = PresenceInput(
        foreground = flags.foreground,
        playing = flags.playing,
        asked = flags.asked,
        msSinceBackgrounded = time - backgroundedAt,
        msSincePlaybackStopped = since(stoppedAt, time),
    )

    fun other(time: Long): PresenceInput? = PresenceInput(
        foreground = flags.foreground,
        playing = flags.other == OtherSpeaker.PLAYING,
        msSinceBackgrounded = time - backgroundedAt,
        msSincePlaybackStopped = since(otherStoppedAt, time),
    ).takeIf { controlsOther && presenceFor(it).wanted }

    private fun since(at: Long?, time: Long) = at?.let { time - it } ?: Long.MAX_VALUE
}

private fun Inputs?.followedBy(flags: Flags, at: Long): Inputs {
    val wasOther = this?.flags?.other == OtherSpeaker.PLAYING
    val begins = flags.other == OtherSpeaker.PLAYING && flags.foreground
    return Inputs(
        flags = flags,
        backgroundedAt = if (this == null || (this.flags.foreground && !flags.foreground)) at else backgroundedAt,
        stoppedAt = if (this?.flags?.playing == true && !flags.playing) at else this?.stoppedAt,
        otherStoppedAt = if (wasOther && flags.other != OtherSpeaker.PLAYING) at else this?.otherStoppedAt,
        controlsOther = flags.other != OtherSpeaker.NONE && (begins || this?.other(at) != null),
    )
}

/* Who needs the service now: this device as a speaker, and the controls of a speaker elsewhere. */
private data class Needs(val own: PresenceInput, val other: PresenceInput?)

/* The service may only be started while the app is visible, so it is started when it becomes wanted
   in front, never from the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresenceDriver(
    foreground: StateFlow<Boolean>,
    playing: StateFlow<Boolean>,
    asked: StateFlow<Boolean>,
    signedIn: StateFlow<Boolean>,
    useAsSpeaker: StateFlow<Boolean>,
    other: StateFlow<OtherSpeaker>,
    serviceInForeground: StateFlow<Boolean>,
    private val now: () -> Long,
    scope: CoroutineScope,
    startService: () -> Unit,
    private val pauseUnprotected: () -> Unit,
) {
    private val needs: StateFlow<Needs?> = combine(foreground, playing, asked, other, ::Flags)
        .runningFold(null as Inputs?) { previous, flags -> previous.followedBy(flags, now()) }
        .filterNotNull()
        .transformLatest { inputs ->
            while (true) {
                val at = now()
                val needs = Needs(inputs.own(at), inputs.other(at))
                emit(needs)
                delay(listOfNotNull(needs.own, needs.other).mapNotNull(::msUntilPresenceChanges).minOrNull() ?: break)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val presence: StateFlow<Presence> = combine(needs, useAsSpeaker) { current, on -> if (on && current != null) presenceFor(current.own) else absent }
        .stateIn(scope, SharingStarted.Eagerly, absent)

    /* Whether the media controls are for the selected speaker, which plays elsewhere, and not for this device. */
    val controlsOther: StateFlow<Boolean> = needs.map { it?.other != null }.stateIn(scope, SharingStarted.Eagerly, false)

    val otherPlays: Boolean get() = needs.value?.other?.playing == true

    val serviceWanted: StateFlow<Boolean> = combine(needs, signedIn, useAsSpeaker) { current, isSignedIn, on ->
        current != null && isServiceWanted(isSignedIn, on, current.own, current.other)
    }
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        mapOf(
            "app foreground" to foreground,
            "asked for from outside" to asked,
            "speaker wanted" to presence.map { it.wanted },
            "controls another speaker" to controlsOther,
            "service wanted" to serviceWanted,
            "service foreground" to serviceInForeground,
        ).forEach { (name, flag) ->
            flag.distinctUntilChanged().onEach { log.i { "$name=$it" } }.launchIn(scope)
        }
        combine(serviceWanted, foreground) { wanted, isForeground -> wanted && isForeground }
            .distinctUntilChanged()
            .filter { it }
            .onEach { startService() }
            .launchIn(scope)
        scope.launch {
            combine(playing, foreground, serviceInForeground) { isPlaying, isForeground, isServiceInForeground ->
                isPlaying && isUnprotectedStart(isForeground, isServiceInForeground)
            }.distinctUntilChanged().collectLatest { unprotected ->
                if (!unprotected) return@collectLatest
                delay(PROMOTION_WAIT_MS)
                repeat(PAUSE_TRIES) { attempt ->
                    log.i { "pausing this device: unprotected (try ${attempt + 1})" }
                    pauseUnprotected()
                    delay(PAUSE_RETRY_MS)
                }
            }
        }
    }

    fun refusePlayback() {
        if (controlsOther.value) return
        log.i { "pausing this device: refused promotion" }
        pauseUnprotected()
    }
}
