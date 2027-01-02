package com.skullpluggery.casaamp.playback

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.SystemVolume
import com.skullpluggery.casaamp.core.audio.requestFor
import com.skullpluggery.casaamp.core.playback.speakerNameOf
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.isServerSupported
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.WarningCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

sealed interface LocalSpeakerStatus {
    data object Off : LocalSpeakerStatus
    data object Connecting : LocalSpeakerStatus
    data class Ready(val playerId: String) : LocalSpeakerStatus
    data class Unavailable(@StringRes val reason: Int) : LocalSpeakerStatus
}

/* The server lists a new player a moment after the player connects, so the list is fetched again
   at 1, 3 and 7 seconds until it shows up; a second after the last fetch it counts as not listed. */
private val listingRetryDelays = listOf(1.seconds, 2.seconds, 4.seconds)
private val listingGrace = 1.seconds
private val disableWait = 1.seconds
private val pauseSeenWait = 2.seconds
private val pauseReplyWait = 5.seconds

private val quietWait = 2.seconds

/* The module retries a failed connection forever, for example behind a proxy that does not pass
   /sendspin; from the fourth try the speaker reads as unavailable until it connects. */
private const val ATTEMPTS_BEFORE_REASON = 4

private val log = playbackLog("Speaker")

private enum class StopReason(@StringRes val paused: Int, @StringRes val notPaused: Int) {
    Starved(R.string.speaker_paused_starved, R.string.speaker_stopped_starved),
    SinkFailed(R.string.speaker_paused_sink_failed, R.string.speaker_stopped_sink_failed),
    DecoderFailed(R.string.speaker_paused_decoder_failed, R.string.speaker_stopped_decoder_failed),
}

private data class Tracked(val state: PlayerState, val failingToConnect: Boolean)

private fun track(previous: Tracked, state: PlayerState): Tracked = Tracked(
    state = state,
    failingToConnect = when (state) {
        is PlayerState.Connecting -> previous.failingToConnect || state.attempt >= ATTEMPTS_BEFORE_REASON
        is PlayerState.Reconnecting -> previous.failingToConnect || state.attempt >= ATTEMPTS_BEFORE_REASON
        else -> false
    },
)

@StringRes
private fun reasonFor(cause: FailureCause): Int = when (cause) {
    FailureCause.Unauthorized, FailureCause.Unpaired -> R.string.speaker_not_accepted
    FailureCause.ServerRejected, FailureCause.IncompatibleProtocol -> R.string.speaker_server_incompatible
    FailureCause.SetupFailed -> R.string.speaker_audio_failed
}

private fun statusOf(state: PlayerState): LocalSpeakerStatus = when (state) {
    PlayerState.Disabled -> LocalSpeakerStatus.Off
    is PlayerState.Connecting, is PlayerState.Reconnecting -> LocalSpeakerStatus.Connecting
    is PlayerState.Connected -> LocalSpeakerStatus.Ready(state.playerId)
    is PlayerState.Failed -> LocalSpeakerStatus.Unavailable(reasonFor(state.cause))
}

private fun reasonName(@StringRes reason: Int): String = when (reason) {
    R.string.speaker_not_accepted -> "notAccepted"
    R.string.speaker_server_incompatible -> "serverIncompatible"
    R.string.speaker_audio_failed -> "audioFailed"
    R.string.speaker_cannot_connect -> "cannotConnect"
    R.string.speaker_not_listed -> "notListed"
    else -> "unknown"
}

private fun statusName(status: LocalSpeakerStatus): String = when (status) {
    LocalSpeakerStatus.Off -> "Off"
    LocalSpeakerStatus.Connecting -> "Connecting"
    is LocalSpeakerStatus.Ready -> "Ready"
    is LocalSpeakerStatus.Unavailable -> "Unavailable(${reasonName(status.reason)})"
}

internal fun statusLine(status: LocalSpeakerStatus, config: LocalPlayerConfig?): String =
    "status ${statusName(status)}, wire ${(config?.endpoint as? Endpoint.WebSocket)?.wire?.name ?: "none"}"

private fun eventName(event: PlayerEvent): String = when (event) {
    is PlayerEvent.PlaybackStarted -> "PlaybackStarted"
    is PlayerEvent.PlaybackStopped -> "PlaybackStopped(${event.cause.name})"
    PlayerEvent.ServerRefreshNeeded -> "ServerRefreshNeeded"
    PlayerEvent.FocusRegained -> "FocusRegained"
    is PlayerEvent.StreamStartedWhileHeld -> "StreamStartedWhileHeld"
    is PlayerEvent.Warning -> "Warning(${event.code::class.simpleName})"
}

private fun audioOf(state: PlayerState): AudioStatus? = when (state) {
    is PlayerState.Connected -> state.audio
    is PlayerState.Reconnecting -> state.audio
    else -> null
}

private fun phaseOf(state: PlayerState): AudioPhase = audioOf(state)?.phase ?: AudioPhase.Idle

class LocalSpeaker(
    session: StateFlow<SessionState>,
    private val token: (baseUrl: String) -> String?,
    private val listedIds: Flow<Collection<String>>,
    private val setOwnPlayerId: (String) -> Unit,
    private val refreshPlayers: suspend () -> Unit,
    private val pauseOwn: suspend () -> Boolean,
    private val stopOwn: suspend () -> Boolean,
    private val resumeOwn: suspend () -> Unit,
    private val volume: VolumeControl,
    private val probe: QualityProbe,
    output: StateFlow<OutputFormat?>,
    /* Without the format of the track that plays now, which must not change what is asked for. */
    routedOutput: StateFlow<OutputFormat?>,
    systemVolume: Flow<SystemVolume>,
    matchOutput: StateFlow<Boolean>,
    private val highSampleRates: StateFlow<Boolean>,
    /* Tries the DAC at them where it has not been yet. */
    private val takesHighRates: () -> Boolean,
    streamFormat: StateFlow<StreamFormat>,
    prefer24Bit: StateFlow<Boolean>,
    metered: StateFlow<Boolean>,
    private val delayMs: StateFlow<Int>,
    private val ownState: StateFlow<OwnPlayback?>,
    private val now: () -> Long,
    name: () -> String,
    private val saveName: (String) -> Unit,
    private val sdkInt: Int,
    /* While another app has the sound and the group this device plays in goes on without it. */
    val silent: StateFlow<Boolean>,
    private val scope: CoroutineScope,
    playerFactory: (config: StateFlow<LocalPlayerConfig?>, scope: CoroutineScope) -> SendspinPlayer,
) {
    private val config = MutableStateFlow<LocalPlayerConfig?>(null)
    private val player = playerFactory(config.asStateFlow(), scope)
    private val wanted = MutableStateFlow(false)
    private val retries = MutableStateFlow(0)
    private val serverUnsupported = MutableStateFlow(false)
    private val unlisted = MutableStateFlow(false)
    private var endpoint: Endpoint.WebSocket? = null
    private var pausedForFocus = false
    private var focusPauseRetries: Job? = null
    private var resuming: Job? = null
    private var restartPending = false
    @Volatile private var restartRequested = false
    private var lastDecision: String? = null
    private var lastRestartMs: Long? = null

    val status: StateFlow<LocalSpeakerStatus> = combine(
        player.state.runningFold(Tracked(PlayerState.Disabled, false), ::track),
        serverUnsupported,
        unlisted,
    ) { (state, failingToConnect), unsupported, notListed ->
        when {
            unsupported -> LocalSpeakerStatus.Unavailable(R.string.speaker_server_incompatible)
            failingToConnect -> LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect)
            notListed && state is PlayerState.Connected -> LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed)
            else -> statusOf(state)
        }
    }.stateIn(scope, SharingStarted.Eagerly, LocalSpeakerStatus.Off)

    /* The server gets ready to play before a stream gets here. Between two tracks neither may
       play for a moment. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val busy: Flow<Boolean> = flow {
        var played = false
        emitAll(
            combine(player.state.map { phaseOf(it) != AudioPhase.Idle }, ownState.map { it != null && (it.playing || it.starting) }, Boolean::or)
                .distinctUntilChanged()
                .transformLatest { plays ->
                    if (played && !plays) delay(quietWait)
                    played = plays
                    emit(plays)
                },
        )
    }

    /* Other rates are asked for by connecting again, which would stop the music when a DAC is plugged in or turns out to
       refuse them, so a change of what its mixer can be set to waits until nothing plays. So does the choice to send them. */
    private fun withRatesOnceQuiet(routed: StateFlow<OutputFormat?>): Flow<Pair<OutputFormat?, Boolean>> {
        var followed = routed.value?.mixerFormats.orEmpty()
        var highRates = highSampleRates.value
        return combine(routed, highSampleRates, busy) { now, chosen, isBusy ->
            if (!isBusy) {
                followed = now?.mixerFormats.orEmpty()
                highRates = chosen && takesHighRates()
            }
            now?.copy(mixerFormats = followed) to highRates
        }
    }

    private val request: SharedFlow<SpeakerRequest> = combine(withRatesOnceQuiet(routedOutput), matchOutput, streamFormat, prefer24Bit, metered) { (out, highRates), match, format, deep, isMetered ->
        requestFor(out, canPlay24Bit(sdkInt), matchOutput = match, format, prefer24Bit = deep, isMetered, highRates)
    }.distinctUntilChanged().onEach {
        val depth = routedOutput.value?.takenDepth ?: "unknown"
        log.i { "request ${it.codec} ${it.bitDepth} bit, hi-res rates ${it.hiResRates}${if (it.keeps44k) "" else ", no 44100 as the DAC's mixer has none"}: ${streamFormat.value}, matching=${matchOutput.value}, above 48 kHz ${if (highSampleRates.value) "allowed" else "not allowed"}, output takes $depth bit" }
    }
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val timingAdjusted: Flow<Boolean> = player.state.map { audioOf(it)?.adjusted == true }.distinctUntilChanged()

    /* What this device adds to the audio path: null until the volume is first read. */
    val stage: StateFlow<LocalStage?> = combine(probe.quality, output, combine(volume.levels(), systemVolume, ::Pair), request, timingAdjusted) { decoded, out, (level, system), asked, adjusted ->
        LocalStage(decoded, out, level.volume, level.muted, asked, adjusted, system)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val isPlaying: StateFlow<Boolean> = player.state.map { phaseOf(it) == AudioPhase.Playing }.stateIn(scope, SharingStarted.Eagerly, false)

    /* Also while a seek or a skip fills the buffer again, when nothing plays yet. */
    val isStreaming: StateFlow<Boolean> = player.state.map { phaseOf(it) != AudioPhase.Idle }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Why the sound here last stopped, for a report. */
    @Volatile var lastStop: Stop? = null
        private set

    class Stop(val cause: String, val atElapsedMs: Long)

    val statusText: String get() = statusName(status.value)

    /** The stream this device asks the server for, null while it is no speaker. */
    val asksFor: String? get() = config.value?.run { "${codecPreference.firstOrNull()?.name ?: "PCM"} $bitDepth bit" }

    private val _name = MutableStateFlow(name())
    val name: StateFlow<String> = _name.asStateFlow()

    private val _stopMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val stopMessages: SharedFlow<Int> = _stopMessages.asSharedFlow()

    init {
        scope.launch {
            combine(session, wanted, request, retries, combine(_name, delayMs, ::Pair)) { state, isWanted, asked, _, _ -> Triple(state, isWanted, asked) }
                .collectLatest { (state, isWanted, asked) -> apply(state, isWanted, asked) }
        }
        scope.launch {
            player.state.map { (it as? PlayerState.Connected)?.playerId }.distinctUntilChanged().collectLatest { playerId ->
                if (playerId != null) announce(playerId)
            }
        }
        scope.launch {
            player.events.collect { event ->
                log.i { "event ${eventName(event)}" }
                handle(event)
            }
        }
        scope.launch { status.collect { log.i { statusLine(it, config.value) } } }
    }

    /* The server learns a name only when the speaker connects, so a new name reconnects it and stops what
       it plays. False when the name is not accepted. */
    fun rename(input: String): Boolean {
        val next = speakerNameOf(input) ?: return false
        if (next != _name.value) {
            saveName(next)
            _name.value = next
        }
        return true
    }

    fun setWanted(wanted: Boolean) {
        this.wanted.value = wanted
    }

    /* A player that failed, or keeps failing to connect, is restarted, so it starts again from its
       first attempt; a connected one, listed or not yet, is only asked to check its link. */
    fun checkConnection() {
        val state = player.state.value
        if (state is PlayerState.Failed || (status.value is LocalSpeakerStatus.Unavailable && state !is PlayerState.Connected)) {
            log.i { "restart requested" }
            restartRequested = true
            retries.update { it + 1 }
        } else {
            player.checkConnection()
        }
    }

    private suspend fun apply(state: SessionState, isWanted: Boolean, request: SpeakerRequest) {
        when (state) {
            is SessionState.SignedOut -> {
                endpoint = null
                serverUnsupported.value = false
                config.value = null
                decided("config off: signed out")
            }
            is SessionState.Connecting -> if (!isWanted) {
                config.value = null
                decided("config off: not wanted")
            }
            is SessionState.Ready -> {
                val supported = isServerSupported(state.server)
                serverUnsupported.value = !supported
                val inputs = if (supported && isWanted) inputsFor(state, request) else null
                if (inputs == null) {
                    config.value = null
                    decided(
                        when {
                            !supported -> "config off: server unsupported"
                            !isWanted -> "config off: not wanted"
                            else -> "config off: no sendspin address or token"
                        },
                    )
                    return
                }
                val next = endpointFor(inputs, endpoint).also { endpoint = it }.let { buildConfig(inputs, it, volume) }
                if (player.state.value is PlayerState.Failed || restartPending || restartRequested) {
                    decided("config restart: player failed=${player.state.value is PlayerState.Failed}, requested=$restartRequested")
                    restartWith(next)
                    decided("config on")
                } else {
                    config.value = next
                    decided("config on")
                }
            }
        }
    }

    private fun decided(decision: String) {
        if (decision == lastDecision) return
        lastDecision = decision
        log.i { decision }
    }

    private fun inputsFor(state: SessionState.Ready, request: SpeakerRequest): SpeakerInputs? {
        val url = ServerAddress.parse(state.baseUrl)?.sendspinUrl ?: return null
        val token = token(state.baseUrl) ?: return null
        return SpeakerInputs(url, token, state.server.serverVersion, name.value, request, delayMs.value)
    }

    /* A failed player only leaves that state when it sees its config go away and come back, so the
       null must reach it before the config is set again, even when a newer session cut the wait short. */
    private suspend fun restartWith(next: LocalPlayerConfig) {
        if (config.value != null) {
            restartPending = true
            config.value = null
        }
        if (restartPending) withTimeoutOrNull(disableWait) { player.state.first { it == PlayerState.Disabled } }
        config.value = next
        restartPending = false
        restartRequested = false
    }

    private suspend fun announce(playerId: String) {
        setOwnPlayerId(playerId)
        log.i { "connected" }
        while (true) {
            awaitListed(playerId)
            listedIds.first { playerId !in it }
            log.i { "own player left the list while connected" }
        }
    }

    private suspend fun awaitListed(playerId: String) {
        log.i { "refreshing the player list (refresh 1)" }
        attempt("refresh", refreshPlayers)
        try {
            listingRetryDelays.forEachIndexed { index, wait ->
                if (listedWithin(playerId, wait)) return listed(refreshes = index + 1)
                log.i { "own player not listed yet (refresh ${index + 2})" }
                attempt("refresh", refreshPlayers)
            }
            if (listedWithin(playerId, listingGrace)) return listed(refreshes = listingRetryDelays.size + 1)
            log.i { "own player not listed after ${listingRetryDelays.size + 1} refreshes" }
            unlisted.value = true
            listedIds.first { playerId in it }
            log.i { "own player listed late" }
        } finally {
            unlisted.value = false
        }
    }

    private fun listed(refreshes: Int) {
        log.i { "own player listed after $refreshes refreshes" }
    }

    private suspend fun listedWithin(playerId: String, wait: Duration): Boolean =
        withTimeoutOrNull(wait) { listedIds.first { playerId in it } } != null

    private suspend fun handle(event: PlayerEvent) {
        when (event) {
            PlayerEvent.ServerRefreshNeeded -> attempt("refresh", refreshPlayers)
            is PlayerEvent.StreamStartedWhileHeld -> dropOut("stream started while held")
            PlayerEvent.FocusRegained -> if (pausedForFocus) {
                focusPauseRetries?.cancel()
                pausedForFocus = false
                log.i { "resuming this device: focus regained" }
                resume()
            }
            is PlayerEvent.PlaybackStopped -> {
                lastStop = Stop(event.cause.name, now())
                // A seek or skip stops with Cleared and the decoder is only reset, never configured again.
                if (event.cause != StopCause.Cleared) probe.clear()
                when (event.cause) {
                    StopCause.FocusLost -> {
                        pausedForFocus = true
                        pauseForFocus()
                    }
                    StopCause.Starved -> dropOutUnlessSilent("starved", StopReason.Starved)
                    StopCause.SinkFailed -> dropOutUnlessSilent("sink failed", StopReason.SinkFailed)
                    StopCause.ServerEnded, StopCause.Cleared, StopCause.Disabled -> Unit
                }
            }
            is PlayerEvent.Warning -> if (event.code is WarningCode.DecoderFailed) {
                probe.clear()
                if (silent.value) log.i { "decoder failed while silent" } else recoverFromDecoderFailure()
            }
            is PlayerEvent.PlaybackStarted -> {
                focusPauseRetries?.cancel()
                pausedForFocus = false
            }
        }
    }

    /* The module ends a stream whose decoder failed and decodes again only from the next stream/start.
       A seek or a resume while playing reaches it as stream/clear, which it ignores once the stream has
       ended; a pause ends the server's stream, so the resume after it sends a fresh stream/start. */
    private suspend fun recoverFromDecoderFailure() {
        val at = now()
        when (decoderRecovery(at, lastRestartMs, userPaused = ownState.value?.playing == false)) {
            DecoderRecovery.Restart -> {
                lastRestartMs = at
                restart()
            }
            DecoderRecovery.Pause -> dropOut("decoder failed again", StopReason.DecoderFailed)
            DecoderRecovery.Leave -> log.i { "decoder failed while paused by the user" }
        }
    }

    private suspend fun restart() {
        resuming?.cancelAndJoin()
        val before = ownState.value
        log.i { "restarting this device's stream: decoder failed" }
        if (!pause()) return say(StopReason.DecoderFailed.notPaused)
        val seen = withTimeoutOrNull(pauseSeenWait) { ownState.first { it == null || !it.playing || it.itemKey != before?.itemKey } }
        if (!shouldResume(before, ownState.value, pauseSeen = seen != null)) {
            log.i { "not resuming this device: its playback changed during the restart" }
            return
        }
        resume(onFailure = { say(StopReason.DecoderFailed.paused) })
    }

    /* The server can take over a minute to answer, so this waits beside the player events, until one of them stops the music again. */
    private fun resume(onFailure: () -> Unit = {}) {
        resuming = scope.launch { if (!attempt("resume", resumeOwn)) onFailure() }
    }

    private fun say(@StringRes message: Int) {
        _stopMessages.tryEmit(message)
    }

    /* What fails here is no reason to leave the group when nothing is heard here anyway. */
    private suspend fun dropOutUnlessSilent(rule: String, reason: StopReason) {
        if (silent.value) log.i { "staying in the group: $rule while silent" } else dropOut(rule, reason)
    }

    private suspend fun dropOut(rule: String, reason: StopReason? = null) {
        log.i { "stopping this device: $rule" }
        resuming?.cancelAndJoin()
        val paused = replied("stop", stopOwn)
        reason?.let { say(if (paused) it.paused else it.notPaused) }
    }

    private suspend fun pauseFor(rule: String): Boolean {
        log.i { "pausing this device: $rule" }
        return pause()
    }

    /* Retried beside the player events, since the focus coming back or a new stream ends the need for it. */
    private suspend fun pauseForFocus() {
        focusPauseRetries?.cancel()
        resuming?.cancelAndJoin()
        if (pauseFor("focus loss")) return
        focusPauseRetries = scope.launch {
            repeat(PAUSE_TRIES - 1) {
                delay(PAUSE_RETRY_MS)
                if (ownState.value?.playing == false || pauseFor("focus loss, again")) return@launch
            }
        }
    }

    private suspend fun pause(): Boolean = replied("pause", pauseOwn)

    /* Later player events wait for this, so it gives up well before the call itself would. */
    private suspend fun replied(what: String, action: suspend () -> Boolean): Boolean {
        var paused = false
        val done = withTimeoutOrNull(pauseReplyWait) { attempt(what) { paused = action() } } ?: false
        return done && paused
    }

    private suspend fun attempt(what: String, action: suspend () -> Unit): Boolean = try {
        action()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.w { "$what failed: ${e::class.simpleName}" }
        false
    }
}
