package com.skullpluggery.casaamp.playback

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

private data class Inputs(val foreground: Boolean, val playing: Boolean, val asked: Boolean, val backgroundedAt: Long, val stoppedAt: Long?)

/* The service may only be started while the app is visible, so it is started when it becomes wanted
   in front, never from the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresenceDriver(
    foreground: StateFlow<Boolean>,
    playing: StateFlow<Boolean>,
    asked: StateFlow<Boolean>,
    signedIn: StateFlow<Boolean>,
    useAsSpeaker: StateFlow<Boolean>,
    serviceInForeground: StateFlow<Boolean>,
    private val now: () -> Long,
    scope: CoroutineScope,
    startService: () -> Unit,
    private val pauseUnprotected: () -> Unit,
) {
    val presence: StateFlow<Presence> = combine(foreground, playing, asked, ::Triple)
        .runningFold(null as Inputs?) { previous, (isForeground, isPlaying, isAsked) ->
            val at = now()
            Inputs(
                foreground = isForeground,
                playing = isPlaying,
                asked = isAsked,
                backgroundedAt = if (previous == null || (previous.foreground && !isForeground)) at else previous.backgroundedAt,
                stoppedAt = if (previous?.playing == true && !isPlaying) at else previous?.stoppedAt,
            )
        }
        .filterNotNull()
        .transformLatest { inputs ->
            while (true) {
                val input = inputs.at(now())
                emit(presenceFor(input))
                delay(msUntilPresenceChanges(input) ?: break)
            }
        }
        .combine(useAsSpeaker) { current, on -> if (on) current else absent }
        .stateIn(scope, SharingStarted.Eagerly, absent)

    val serviceWanted: StateFlow<Boolean> = combine(presence, signedIn) { current, isSignedIn -> current.serviceRunning && isSignedIn }
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        mapOf(
            "app foreground" to foreground,
            "asked for from outside" to asked,
            "speaker wanted" to presence.map { it.wanted },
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
        log.i { "pausing this device: refused promotion" }
        pauseUnprotected()
    }

    private fun Inputs.at(time: Long) = PresenceInput(
        foreground = foreground,
        playing = playing,
        asked = asked,
        msSinceBackgrounded = time - backgroundedAt,
        msSincePlaybackStopped = stoppedAt?.let { time - it } ?: Long.MAX_VALUE,
    )
}
