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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/* Audio can reach playing just after the app leaves the front, before media3 has published its promotion. */
private const val PROMOTION_WAIT_MS = 2_000L

private val log = playbackLog("Presence")

private data class Inputs(val foreground: Boolean, val playing: Boolean, val backgroundedAt: Long, val stoppedAt: Long?)

/* The service may only be started while the app is visible, so it is started when it becomes wanted
   in front, never from the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresenceDriver(
    foreground: StateFlow<Boolean>,
    playing: StateFlow<Boolean>,
    signedIn: StateFlow<Boolean>,
    serviceInForeground: StateFlow<Boolean>,
    private val now: () -> Long,
    scope: CoroutineScope,
    startService: () -> Unit,
    private val pauseUnprotected: () -> Unit,
) {
    val presence: StateFlow<Presence> = combine(foreground, playing, ::Pair)
        .runningFold(null as Inputs?) { previous, (isForeground, isPlaying) ->
            val at = now()
            Inputs(
                foreground = isForeground,
                playing = isPlaying,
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
        .stateIn(scope, SharingStarted.Eagerly, Presence(wanted = false, serviceRunning = false))

    val serviceWanted: StateFlow<Boolean> = combine(presence, signedIn) { current, isSignedIn -> current.serviceRunning && isSignedIn }
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        combine(foreground, presence, serviceWanted, serviceInForeground) { isForeground, current, isServiceWanted, isServiceForeground ->
            "presence: app foreground=$isForeground, wanted=${current.wanted}, " +
                "service wanted=$isServiceWanted, service foreground=$isServiceForeground"
        }
            .distinctUntilChanged()
            .onEach { line -> log.i { line } }
            .launchIn(scope)
        combine(serviceWanted, foreground) { wanted, isForeground -> wanted && isForeground }
            .distinctUntilChanged()
            .filter { it }
            .onEach { startService() }
            .launchIn(scope)
        scope.launch {
            playing
                .runningFold(false to false) { (_, was), isPlaying -> was to isPlaying }
                .collectLatest { (was, isPlaying) ->
                    if (was || !isPlaying || !isUnprotectedStart(foreground.value, serviceInForeground.value)) return@collectLatest
                    if (withTimeoutOrNull(PROMOTION_WAIT_MS) { foreground.first { it } } != null) {
                        log.i { "unprotected-start wait cancelled: the app returned to the foreground" }
                        return@collectLatest
                    }
                    if (playing.value && isUnprotectedStart(foreground.value, serviceInForeground.value)) {
                        log.i { "pausing this TV: unprotected start, not promoted within ${PROMOTION_WAIT_MS} ms" }
                        pauseUnprotected()
                    }
                }
        }
    }

    fun refusePlayback() {
        log.i { "pausing this TV: refused promotion" }
        pauseUnprotected()
    }

    private fun Inputs.at(time: Long) = PresenceInput(
        foreground = foreground,
        playing = playing,
        msSinceBackgrounded = time - backgroundedAt,
        msSincePlaybackStopped = stoppedAt?.let { time - it } ?: Long.MAX_VALUE,
    )
}
