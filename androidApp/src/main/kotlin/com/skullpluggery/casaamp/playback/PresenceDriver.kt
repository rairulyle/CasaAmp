package com.skullpluggery.casaamp.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/* A seek or a new stream drops the audio out of playing for a moment; the service must outlast that,
   because once stopped in the background it cannot be started again. */
private const val PLAYBACK_SETTLE_MS = 5_000L

private data class Inputs(val foreground: Boolean, val playing: Boolean, val backgroundedAt: Long, val stoppedAt: Long?)

/* Holds what presenceFor needs and evaluates it again whenever an input changes or a grace period runs out.
   The service may only be started from the foreground, so it is started when this TV plays while the app
   is in front, never when playback begins in the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresenceDriver(
    foreground: Flow<Boolean>,
    playing: Flow<Boolean>,
    private val now: () -> Long,
    scope: CoroutineScope,
    startService: () -> Unit,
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
                val time = now()
                val settling = inputs.settlingAt(time)
                val input = inputs.at(time, settling)
                emit(presenceFor(input))
                delay(settling ?: msUntilPresenceChanges(input) ?: break)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, Presence(wanted = false, serviceRunning = false))

    init {
        combine(presence, foreground) { current, isForeground -> current.serviceRunning && isForeground }
            .distinctUntilChanged()
            .filter { it }
            .onEach { startService() }
            .launchIn(scope)
    }

    private fun Inputs.settlingAt(time: Long): Long? =
        stoppedAt?.takeIf { !playing }?.let { PLAYBACK_SETTLE_MS - (time - it) }?.takeIf { it > 0 }

    private fun Inputs.at(time: Long, settling: Long?) = PresenceInput(
        foreground = foreground,
        playing = playing || settling != null,
        msSinceBackgrounded = time - backgroundedAt,
        msSincePlaybackStopped = stoppedAt?.let { time - it } ?: Long.MAX_VALUE,
    )
}
