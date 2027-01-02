package com.skullpluggery.casaamp.playback

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.RunningMixer
import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.SystemVolume
import com.skullpluggery.casaamp.core.audio.runningAt
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.session.SessionState
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioFormatSpec
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.WarningCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val PLAYER_ID = "own-player"

internal class FakePlayer(val config: StateFlow<LocalPlayerConfig?>, scope: CoroutineScope) : SendspinPlayer {
    override val state = MutableStateFlow<PlayerState>(PlayerState.Disabled)
    override val events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 16)
    val history = mutableListOf<LocalPlayerConfig?>()
    var checks = 0
    var disableDelayMs = 0L
    var missedRestart = false

    /* Like the module: a cleared config disables the player, and a config that arrives while it is
       still failed is not a restart. */
    init {
        scope.launch {
            config.collect {
                history += it
                when {
                    it == null && disableDelayMs == 0L -> state.value = PlayerState.Disabled
                    it == null -> scope.launch {
                        delay(disableDelayMs)
                        state.value = PlayerState.Disabled
                    }
                    state.value is PlayerState.Failed -> missedRestart = true
                }
            }
        }
    }

    override fun hold(held: Boolean) = Unit

    override fun checkConnection() {
        checks++
    }

    fun connect(id: String = PLAYER_ID, phase: AudioPhase = AudioPhase.Idle, adjusted: Boolean = false) {
        state.value = PlayerState.Connected(id, "Home", ClockQuality.Good, AudioStatus(phase, 0, false, adjusted))
    }

    suspend fun emit(event: PlayerEvent) = events.emit(event)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class Harness(scope: TestScope, sdkInt: Int = 34) {
    val session = MutableStateFlow<SessionState>(SessionState.SignedOut())
    var token: String? = "token-1"
    var tokenAddress = "https://music.example.com"
    val listed = MutableStateFlow<Set<String>>(emptySet())
    val calls = mutableListOf<String>()
    val saved = mutableListOf<String>()
    var failPause = false
    var pauseTakes = 0L
    var pauseSent = true
    val probe = QualityProbe(FakeDecoders())
    val output = MutableStateFlow<OutputFormat?>(null)
    val running = MutableStateFlow<RunningMixer?>(null)
    val systemVolume = MutableStateFlow(SystemVolume.FULL)
    val matchOutput = MutableStateFlow(true)
    val highSampleRates = MutableStateFlow(true)
    var dacTakesHighRates = true
    val streamFormat = MutableStateFlow(StreamFormat.LOSSLESS)
    val prefer24Bit = MutableStateFlow(true)
    val metered = MutableStateFlow(false)
    val delayMs = MutableStateFlow(0)
    val own = MutableStateFlow<OwnPlayback?>(OwnPlayback("track-1", playing = true))
    var failResume = false
    var resumeTakes = 0L
    var onPause: () -> Unit = { own.value = own.value?.copy(playing = false) }
    var nowMs = 0L
    val silent = MutableStateFlow(false)
    lateinit var player: FakePlayer
    val volume = GainVolumeControl(MapSettings())
    val speaker = LocalSpeaker(
        session = session,
        token = { baseUrl -> token.takeIf { baseUrl == tokenAddress } },
        listedIds = listed,
        setOwnPlayerId = { calls += "own:$it" },
        refreshPlayers = { calls += "refresh" },
        pauseOwn = { stops("pause") },
        stopOwn = { stops("stop") },
        resumeOwn = {
            calls += "resume"
            delay(resumeTakes)
            if (failResume) throw NotConnectedException()
            own.value = own.value?.copy(playing = true)
        },
        volume = volume,
        probe = probe,
        output = combine(output, running) { out, mixer -> out?.runningAt(mixer) }.stateIn(scope.backgroundScope, SharingStarted.Eagerly, output.value),
        routedOutput = output,
        systemVolume = systemVolume,
        matchOutput = matchOutput,
        highSampleRates = highSampleRates,
        takesHighRates = { dacTakesHighRates },
        streamFormat = streamFormat,
        prefer24Bit = prefer24Bit,
        metered = metered,
        delayMs = delayMs,
        ownState = own,
        now = { nowMs },
        name = { "Living Room TV" },
        saveName = { saved += it },
        sdkInt = sdkInt,
        silent = silent,
        scope = scope.backgroundScope,
        playerFactory = { config, playerScope -> FakePlayer(config, playerScope).also { player = it } },
    )

    private suspend fun stops(call: String): Boolean {
        calls += call
        if (failPause) throw NotConnectedException()
        delay(pauseTakes)
        if (pauseSent) onPause()
        return pauseSent
    }

    val config: LocalPlayerConfig? get() = player.config.value

    fun ready(seq: Int = 1, version: String = "2.10.16", schema: Int = 45) {
        session.value = SessionState.Ready(ServerInfo("id", version, schema), "demo", seq, "https://music.example.com")
    }

    fun connecting() {
        session.value = SessionState.Connecting("https://music.example.com", "demo")
    }

    fun refreshes() = calls.count { it == "refresh" }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LocalSpeakerTest {
    private fun test(sdkInt: Int = 34, body: suspend TestScope.(Harness) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        body(Harness(this, sdkInt))
    }

    @Test
    fun configIsNullUntilReadyAndWanted() = test { h ->
        assertNull(h.config)
        h.ready()
        assertNull(h.config)
        h.speaker.setWanted(true)
        val config = assertNotNull(h.config)
        val endpoint = config.endpoint as Endpoint.WebSocket
        assertEquals("wss://music.example.com/sendspin", endpoint.url)
        assertEquals("token-1", endpoint.authToken)
        assertEquals("Living Room TV", config.deviceName)
        assertEquals(24, config.bitDepth)
        assertEquals(SampleRateRange.STANDARD, config.sampleRates)
        h.speaker.setWanted(false)
        assertNull(h.config)
    }

    @Test
    fun configSurvivesAControlConnectionBlip() = test { h ->
        h.speaker.setWanted(true)
        h.ready(seq = 1)
        val config = assertNotNull(h.config)
        h.connecting()
        assertSame(config, h.config)
        h.ready(seq = 2)
        assertSame(config, h.config)
        assertEquals(listOf(null, config), h.player.history)
    }

    @Test
    fun signOutClearsConfig() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        assertNotNull(h.config)
        h.connecting()
        h.session.value = SessionState.SignedOut()
        assertNull(h.config)
    }

    @Test
    fun noConfigWhileTheTokenBelongsToAnotherAddress() = test { h ->
        h.tokenAddress = "https://other.example.com"
        h.speaker.setWanted(true)
        h.ready()
        assertNull(h.config)
    }

    @Test
    fun endpointInstanceIsReusedAcrossConfigUpdates() = test { h ->
        h.speaker.setWanted(true)
        h.ready(seq = 1)
        val first = assertNotNull(h.config)
        h.speaker.setWanted(false)
        h.speaker.setWanted(true)
        val second = assertNotNull(h.config)
        assertNotSame(first, second)
        assertSame(first.endpoint, second.endpoint)
        h.ready(seq = 2)
        assertSame(first.endpoint, h.config?.endpoint)
    }

    @Test
    fun connectedSetsOwnPlayerIdAndRefreshes() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.state.value = PlayerState.Connecting(1)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
        h.listed.value += PLAYER_ID
        h.player.connect()
        assertEquals(LocalSpeakerStatus.Ready(PLAYER_ID), h.speaker.status.value)
        assertEquals(listOf("own:$PLAYER_ID", "refresh"), h.calls)
        h.player.connect(phase = AudioPhase.Playing)
        advanceUntilIdle()
        assertEquals(1, h.refreshes())
    }

    @Test
    fun ownPlayerNotListedYetTriggersBoundedRefreshes() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        assertEquals(1, h.refreshes())
        advanceTimeBy(999)
        assertEquals(1, h.refreshes())
        advanceTimeBy(2)
        assertEquals(2, h.refreshes())
        advanceTimeBy(2_000)
        assertEquals(3, h.refreshes())
        advanceTimeBy(4_000)
        assertEquals(4, h.refreshes())
        advanceTimeBy(60_000)
        assertEquals(4, h.refreshes())

        h.player.state.value = PlayerState.Reconnecting(1, null, AudioStatus.IDLE)
        h.player.connect()
        assertEquals(5, h.refreshes())
        advanceTimeBy(1_001)
        assertEquals(6, h.refreshes())
        h.listed.value += PLAYER_ID
        advanceTimeBy(60_000)
        assertEquals(6, h.refreshes())
    }

    @Test
    fun stillNotListedAfterTheRefreshesShowsTheReason() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        advanceTimeBy(7_001)
        assertEquals(LocalSpeakerStatus.Ready(PLAYER_ID), h.speaker.status.value)
        advanceTimeBy(1_000)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), h.speaker.status.value)
        advanceTimeBy(60_000)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), h.speaker.status.value)
        assertEquals(4, h.refreshes())
    }

    @Test
    fun listedLaterClearsTheReason() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        advanceTimeBy(9_000)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), h.speaker.status.value)
        h.listed.value += PLAYER_ID
        assertEquals(LocalSpeakerStatus.Ready(PLAYER_ID), h.speaker.status.value)
    }

    @Test
    fun repeatedConnectFailuresShowTheReason() = test { h ->
        h.player.state.value = PlayerState.Connecting(0)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
        h.player.state.value = PlayerState.Reconnecting(3, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
        h.player.state.value = PlayerState.Reconnecting(4, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), h.speaker.status.value)
        h.player.state.value = PlayerState.Connecting(5)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), h.speaker.status.value)
    }

    @Test
    fun connectingAgainAfterAReasonKeepsItUntilConnected() = test { h ->
        h.player.state.value = PlayerState.Reconnecting(4, null, AudioStatus.IDLE)
        h.player.state.value = PlayerState.Connecting(0)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), h.speaker.status.value)
        h.player.state.value = PlayerState.Reconnecting(1, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), h.speaker.status.value)
        h.listed.value += PLAYER_ID
        h.player.connect()
        assertEquals(LocalSpeakerStatus.Ready(PLAYER_ID), h.speaker.status.value)
        h.player.state.value = PlayerState.Reconnecting(1, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
    }

    @Test
    fun failedMapsToUnavailableWithTheReasonForEachCause() = test { h ->
        val expected = mapOf(
            FailureCause.Unauthorized to R.string.speaker_not_accepted,
            FailureCause.Unpaired to R.string.speaker_not_accepted,
            FailureCause.ServerRejected to R.string.speaker_server_incompatible,
            FailureCause.IncompatibleProtocol to R.string.speaker_server_incompatible,
            FailureCause.SetupFailed to R.string.speaker_audio_failed,
        )
        expected.forEach { (cause, reason) ->
            h.player.state.value = PlayerState.Failed(cause)
            assertEquals(LocalSpeakerStatus.Unavailable(reason), h.speaker.status.value, cause.name)
        }
        h.player.state.value = PlayerState.Disabled
        assertEquals(LocalSpeakerStatus.Off, h.speaker.status.value)
        h.player.state.value = PlayerState.Reconnecting(2, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
    }

    @Test
    fun failedIsRetriedOnTheNextReadyOrForeground() = test { h ->
        h.speaker.setWanted(true)
        h.ready(seq = 1)
        val config = assertNotNull(h.config)
        h.player.state.value = PlayerState.Failed(FailureCause.Unpaired)
        h.connecting()
        h.ready(seq = 2)
        advanceUntilIdle()
        assertEquals(listOf(null, config, null, config), h.player.history)

        h.player.state.value = PlayerState.Failed(FailureCause.SetupFailed)
        h.speaker.checkConnection()
        advanceUntilIdle()
        assertEquals(listOf(null, config, null, config, null, config), h.player.history)
        assertEquals(0, h.player.checks)
        h.player.connect()
        h.speaker.checkConnection()
        assertEquals(1, h.player.checks)
    }

    @Test
    fun checkingAfterRepeatedConnectFailuresRestartsTheSpeaker() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        val config = assertNotNull(h.config)
        h.player.state.value = PlayerState.Reconnecting(4, 1_000, AudioStatus.IDLE)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect), h.speaker.status.value)
        h.speaker.checkConnection()
        advanceUntilIdle()
        assertEquals(listOf(null, config, null, config), h.player.history)
        assertEquals(0, h.player.checks)
        h.player.state.value = PlayerState.Connecting(0)
        assertEquals(LocalSpeakerStatus.Connecting, h.speaker.status.value)
    }

    @Test
    fun checkingAConnectedSpeakerThatIsNotListedDoesNotRestartIt() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        val config = assertNotNull(h.config)
        h.player.connect()
        advanceTimeBy(9_000)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), h.speaker.status.value)
        h.speaker.checkConnection()
        advanceUntilIdle()
        assertEquals(listOf(null, config), h.player.history)
        assertEquals(1, h.player.checks)
    }

    @Test
    fun aRestartInterruptedByANewSessionStillRestarts() = test { h ->
        h.player.disableDelayMs = 500
        h.speaker.setWanted(true)
        h.ready(seq = 1)
        val config = assertNotNull(h.config)
        h.player.state.value = PlayerState.Failed(FailureCause.Unpaired)
        h.ready(seq = 2)
        advanceTimeBy(100)
        h.connecting()
        h.ready(seq = 3)
        advanceTimeBy(2_000)
        assertFalse(h.player.missedRestart)
        assertEquals(PlayerState.Disabled, h.player.state.value)
        assertEquals(listOf(null, config, null, config), h.player.history)
    }

    @Test
    fun oldServerIsUnavailableAndBuildsNoConfig() = test { h ->
        h.speaker.setWanted(true)
        h.ready(version = "2.10.6", schema = 45)
        assertNull(h.config)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_server_incompatible), h.speaker.status.value)
        h.ready(seq = 2, version = "2.10.16", schema = 44)
        assertNull(h.config)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_server_incompatible), h.speaker.status.value)
        h.session.value = SessionState.SignedOut()
        assertEquals(LocalSpeakerStatus.Off, h.speaker.status.value)
    }

    @Test
    fun focusLostPausesAndFocusRegainedResumesOnlyIfWePaused() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals(emptyList(), h.calls)
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        assertEquals(listOf("pause"), h.calls)
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals(listOf("pause", "resume"), h.calls)
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals(listOf("pause", "resume"), h.calls)
    }

    @Test
    fun focusRegainedAfterTheUserResumedDoesNothing() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        h.player.emit(PlayerEvent.PlaybackStarted(PLAYER_ID))
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals(listOf("pause"), h.calls)
    }

    private suspend fun TestScope.loseFocusWithoutAConnection(h: Harness) {
        h.speaker.setWanted(true)
        h.ready()
        h.listed.value += PLAYER_ID
        h.player.connect()
        h.calls.clear()
        h.failPause = true
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        advanceTimeBy(5_001)
        assertEquals(listOf("pause", "pause"), h.calls)
    }

    @Test
    fun aFocusLossWhosePauseFailsIsPausedOnceTheConnectionIsBack() = test { h ->
        loseFocusWithoutAConnection(h)
        h.failPause = false
        advanceTimeBy(120_000)
        assertEquals(listOf("pause", "pause", "pause"), h.calls)
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals("resume", h.calls.last())
    }

    @Test
    fun aFocusLossStopsAskingForThePauseAfterAMinute() = test { h ->
        loseFocusWithoutAConnection(h)
        advanceTimeBy(600_000)
        assertEquals(12, h.calls.size)
    }

    @Test
    fun aFocusLossIsNotPausedAgainOnceTheMusicPausedStartedOrTheFocusCameBack() {
        val endings = listOf<suspend (Harness) -> Unit>(
            { it.own.value = OwnPlayback("track-1", playing = false) },
            { it.player.emit(PlayerEvent.PlaybackStarted(PLAYER_ID)) },
            { it.player.emit(PlayerEvent.FocusRegained) },
        )
        endings.forEach { end ->
            test { h ->
                loseFocusWithoutAConnection(h)
                end(h)
                advanceTimeBy(120_000)
                assertEquals(2, h.calls.count { it == "pause" })
            }
        }
    }

    @Test
    fun starvedAndSinkFailedStopOnlyThisDevice() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.failPause = true
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.SinkFailed))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.ServerEnded))
        h.player.emit(PlayerEvent.FocusRegained)
        assertEquals(listOf("stop", "stop"), h.calls)
    }

    @Test
    fun whatFailsWhileSilentInAGroupKeepsThisDeviceInIt() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.silent.value = true
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.SinkFailed))
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        advanceUntilIdle()
        assertEquals(emptyList(), h.calls)
        h.silent.value = false
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        assertEquals(listOf("stop"), h.calls)
    }

    @Test
    fun starvedAndSinkFailedSayWhy() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.SinkFailed))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.ServerEnded))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        assertEquals(listOf(R.string.speaker_paused_starved, R.string.speaker_paused_sink_failed), said)
    }

    @Test
    fun aDecoderFailureRestartsTheStreamOnceQuietly() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.player.emit(PlayerEvent.Warning(WarningCode.ClockUnstable))
        assertEquals(emptyList(), h.calls)
        h.nowMs = 10_000
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("pause", "resume"), h.calls)
        assertEquals(emptyList(), said)
    }

    @Test
    fun aSecondDecoderFailureWithin30SecondsStopsOnlyThisDeviceAndSaysWhy() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.nowMs = 10_000
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        h.calls.clear()
        h.nowMs = 39_999
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("stop"), h.calls)
        assertEquals(listOf(R.string.speaker_paused_decoder_failed), said)
    }

    @Test
    fun aDecoderFailureAfter30SecondsRestartsAgain() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.nowMs = 10_000
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        h.calls.clear()
        h.nowMs = 40_000
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("pause", "resume"), h.calls)
    }

    @Test
    fun aFailedResumeAfterTheRestartSaysTheTvIsPaused() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.failResume = true
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("pause", "resume"), h.calls)
        assertEquals(listOf(R.string.speaker_paused_decoder_failed), said)
    }

    @Test
    fun aSlowResumeDoesNotHoldUpTheNextFocusLoss() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.resumeTakes = 75_000
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        h.player.emit(PlayerEvent.FocusRegained)
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        assertEquals(listOf("pause", "resume", "pause"), h.calls)
    }

    @Test
    fun aSlowResumeAfterARestartHoldsUpNoFailureAndSaysNothingMore() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.listed.value += PLAYER_ID
        h.player.connect()
        h.calls.clear()
        h.resumeTakes = 75_000
        h.failResume = true
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.SinkFailed))
        assertEquals(listOf("pause", "resume", "stop"), h.calls)
        advanceTimeBy(120_000)
        assertEquals(listOf(R.string.speaker_paused_sink_failed), said)
    }

    @Test
    fun aFailedPauseIsNotFollowedByAResumeAndSaysWhy() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.failPause = true
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("pause"), h.calls)
        assertEquals(listOf(R.string.speaker_stopped_decoder_failed), said)
    }

    private suspend fun TestScope.saidAfterStarving(h: Harness): List<Int> {
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        return said
    }

    @Test
    fun aPauseWithoutAReplyIsGivenUpAfterFiveSeconds() = test { h ->
        h.pauseTakes = 30_000
        val said = saidAfterStarving(h)
        advanceTimeBy(4_999)
        assertEquals(emptyList(), said)
        advanceTimeBy(2)
        assertEquals(listOf(R.string.speaker_stopped_starved), said)
    }

    @Test
    fun aDeviceThatLeftItsGroupOrIsNotListedDoesNotSayPaused() = test { h ->
        h.pauseSent = false
        assertEquals(listOf(R.string.speaker_stopped_starved), saidAfterStarving(h))
    }

    @Test
    fun aRestartGivesItsPauseUpAfterFiveSeconds() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.pauseTakes = 30_000
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        advanceTimeBy(5_001)
        assertEquals(listOf(R.string.speaker_stopped_decoder_failed), said)
        assertFalse("resume" in h.calls)
    }

    @Test
    fun anOwnPlayerThatLeavesTheListWhileConnectedIsLookedForAgain() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.listed.value += PLAYER_ID
        h.player.connect()
        advanceTimeBy(60_000)
        assertEquals(1, h.refreshes())
        h.listed.value -= PLAYER_ID
        assertEquals(2, h.refreshes())
        advanceTimeBy(8_001)
        assertEquals(LocalSpeakerStatus.Unavailable(R.string.speaker_not_listed), h.speaker.status.value)
        h.listed.value += PLAYER_ID
        assertEquals(LocalSpeakerStatus.Ready(PLAYER_ID), h.speaker.status.value)
    }

    @Test
    fun aStopWhosePauseFailsDoesNotSayPaused() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.failPause = true
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        assertEquals(listOf(R.string.speaker_stopped_starved), said)
    }

    @Test
    fun aTrackChangeDuringTheRestartIsLeftAlone() = test { h ->
        val said = mutableListOf<Int>()
        backgroundScope.launch { h.speaker.stopMessages.collect { said += it } }
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.onPause = { h.own.value = OwnPlayback("track-2", playing = true) }
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(listOf("pause"), h.calls)
        assertEquals(emptyList(), said)
    }

    @Test
    fun aRestartWhosePauseIsNotSeenStillResumes() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.onPause = {}
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        advanceTimeBy(3_000)
        assertEquals(listOf("pause", "resume"), h.calls.filter { it != "refresh" })
    }

    @Test
    fun aDecoderFailureWhileTheUserPausedDoesNothing() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.connect()
        h.calls.clear()
        h.own.value = OwnPlayback("track-1", playing = false)
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertEquals(emptyList(), h.calls)
    }

    @Test
    fun streamStartedWhileHeldStopsOnlyThisDevice() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.calls.clear()
        h.player.emit(PlayerEvent.StreamStartedWhileHeld(PLAYER_ID))
        assertEquals(listOf("stop"), h.calls)
    }

    @Test
    fun serverRefreshNeededRefreshes() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.player.emit(PlayerEvent.ServerRefreshNeeded)
        assertEquals(1, h.refreshes())
    }

    @Test
    fun aSeekKeepsTheQuality() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 48000, 24), null)
        h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Cleared))
        assertEquals(StreamQualityInfo("FLAC", 48000, 24), h.speaker.stage.value?.decoded)
    }

    @Test
    fun endingStopsClearTheQuality() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        (StopCause.entries - StopCause.Cleared).forEach { cause ->
            h.probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 48000, 24), null)
            assertEquals(StreamQualityInfo("FLAC", 48000, 24), h.speaker.stage.value?.decoded)
            h.player.emit(PlayerEvent.PlaybackStopped(cause))
            assertNull(h.speaker.stage.value?.decoded, cause.name)
        }
    }

    @Test
    fun aDecoderFailureClearsTheQuality() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        h.probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 48000, 24), null)
        h.player.emit(PlayerEvent.Warning(WarningCode.ClockUnstable))
        assertEquals(StreamQualityInfo("FLAC", 48000, 24), h.speaker.stage.value?.decoded)
        h.player.emit(PlayerEvent.Warning(WarningCode.DecoderFailed(AudioCodec.FLAC)))
        assertNull(h.speaker.stage.value?.decoded)
    }

    @Test
    fun theDetectedOutputChoosesTheRequest() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        assertEquals(listOf(AudioCodec.FLAC), assertNotNull(h.config).codecPreference)
        assertEquals(24, assertNotNull(h.config).bitDepth)
        h.output.value = OutputFormat(48_000, 16, fromDevice = true)
        assertEquals(emptyList(), assertNotNull(h.config).codecPreference)
        assertEquals(16, assertNotNull(h.config).bitDepth)
        h.matchOutput.value = false
        assertEquals(listOf(AudioCodec.FLAC), assertNotNull(h.config).codecPreference)
        assertEquals(24, assertNotNull(h.config).bitDepth)
    }

    private val usb = OutputFormat(48_000, null, fromDevice = true, OutputDevice("DAC", OutputRoute.USB, 192_000, 24))
    private val dac = usb.copy(mixerFormats = listOf(MixerFormat(44_100, 16), MixerFormat(48_000, 24), MixerFormat(192_000, 24)))
    private val highRates = SampleRateRange.STANDARD + listOf(192_000)

    private fun Harness.rates() = assertNotNull(config).sampleRates

    /* As the module and the server see it. */
    private fun Harness.plays(playing: Boolean) {
        own.value = OwnPlayback("track-1", playing)
        player.connect(phase = if (playing) AudioPhase.Playing else AudioPhase.Idle)
    }

    @Test
    fun theRatesOfADacAreAskedForAndGivenUpOnlyOnceNothingPlays() = test { h ->
        h.output.value = usb
        h.speaker.setWanted(true)
        h.ready()
        h.plays(true)
        h.output.value = dac
        advanceTimeBy(60_000)
        assertEquals(SampleRateRange.STANDARD, h.rates())
        h.plays(false)
        advanceTimeBy(1_000)
        h.plays(true)
        advanceTimeBy(60_000)
        assertEquals(SampleRateRange.STANDARD, h.rates(), "a moment between two tracks is not the end")
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(highRates, h.rates())
        h.plays(true)
        h.output.value = usb
        advanceTimeBy(60_000)
        assertEquals(highRates, h.rates())
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(SampleRateRange.STANDARD, h.rates())
    }

    @Test
    fun highRatesAreAskedForOnlyWhereChosenAndAChangeWaitsUntilNothingPlays() = test { h ->
        h.highSampleRates.value = false
        h.output.value = dac
        h.speaker.setWanted(true)
        h.ready()
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(SampleRateRange.STANDARD, h.rates())
        h.plays(true)
        val before = h.player.history.size
        h.highSampleRates.value = true
        advanceTimeBy(60_000)
        assertEquals(before, h.player.history.size, "the music goes on as it is")
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(highRates, h.rates())
        h.plays(true)
        h.highSampleRates.value = false
        advanceTimeBy(60_000)
        assertEquals(highRates, h.rates())
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(SampleRateRange.STANDARD, h.rates())
    }

    @Test
    fun highRatesThatTheDacDoesNotTakeWhenTriedAreNotAskedFor() = test { h ->
        h.highSampleRates.value = false
        h.output.value = dac
        h.speaker.setWanted(true)
        h.ready()
        h.plays(false)
        advanceTimeBy(2_100)
        h.dacTakesHighRates = false
        h.highSampleRates.value = true
        advanceTimeBy(2_100)
        assertEquals(SampleRateRange.STANDARD, h.rates())
    }

    @Test
    fun theFormatOfTheTrackThatPlaysNeverChangesWhatIsAskedFor() = test { h ->
        h.output.value = usb
        h.speaker.setWanted(true)
        h.ready()
        h.plays(true)
        val before = h.player.history.size
        h.output.value = dac
        h.running.value = RunningMixer(192_000, 24)
        h.running.value = RunningMixer(44_100, 16)
        assertEquals(before, h.player.history.size)
        assertEquals(16, h.speaker.stage.value?.output?.bitDepth)
    }

    @Test
    fun theRatesWaitWhileTheServerStillPreparesWhatItPlays() = test { h ->
        h.output.value = usb
        h.speaker.setWanted(true)
        h.ready()
        h.plays(false)
        advanceTimeBy(60_000)
        h.own.value = OwnPlayback("track-1", playing = false, starting = true)
        h.output.value = dac
        advanceTimeBy(60_000)
        assertEquals(SampleRateRange.STANDARD, h.rates())
        h.own.value = OwnPlayback("track-1", playing = true)
        advanceTimeBy(60_000)
        assertEquals(SampleRateRange.STANDARD, h.rates())
        h.plays(true)
        h.plays(false)
        advanceTimeBy(2_100)
        assertEquals(highRates, h.rates())
    }

    @Test
    fun aDacPluggedInWhileNothingPlaysIsAskedForInOneGo() = test { h ->
        h.output.value = usb
        h.speaker.setWanted(true)
        h.ready()
        h.plays(false)
        advanceTimeBy(60_000)
        val before = h.player.history.size
        h.output.value = usb.copy(bitDepth = 16, mixerFormats = listOf(MixerFormat(44_100, 16), MixerFormat(48_000, 16), MixerFormat(192_000, 16)))
        advanceTimeBy(60_000)
        assertEquals(before + 1, h.player.history.size)
        assertEquals(highRates, h.rates())
        assertEquals(16, h.config?.bitDepth)
    }

    @Test
    fun anAutomaticFormatFollowsTheNetworkAndAChosenOneDoesNot() = test { h ->
        h.streamFormat.value = StreamFormat.AUTOMATIC
        h.speaker.setWanted(true)
        h.ready()
        assertEquals(listOf(AudioCodec.FLAC), assertNotNull(h.config).codecPreference)
        h.metered.value = true
        assertEquals(listOf(AudioCodec.OPUS), assertNotNull(h.config).codecPreference)
        h.streamFormat.value = StreamFormat.LOSSLESS
        assertEquals(listOf(AudioCodec.FLAC), assertNotNull(h.config).codecPreference)
        val before = h.player.history.size
        h.metered.value = false
        h.metered.value = true
        assertEquals(before, h.player.history.size)
        h.streamFormat.value = StreamFormat.OPUS
        assertEquals(listOf(AudioCodec.OPUS), assertNotNull(h.config).codecPreference)
    }

    @Test
    fun aChosenCodecIsAskedForAsItIsWhileConnected() = test { h ->
        h.output.value = OutputFormat(48_000, 16, fromDevice = true)
        h.metered.value = true
        h.speaker.setWanted(true)
        h.ready()
        fun asked() = assertNotNull(h.config).run { codecPreference to bitDepth }
        val endpoint = assertNotNull(h.config).endpoint
        val before = h.player.history.size
        h.streamFormat.value = StreamFormat.FLAC
        assertEquals(listOf(AudioCodec.FLAC) to 24, asked())
        h.prefer24Bit.value = false
        assertEquals(listOf(AudioCodec.FLAC) to 16, asked())
        h.streamFormat.value = StreamFormat.PCM
        assertEquals(listOf(AudioCodec.PCM) to 16, asked())
        h.prefer24Bit.value = true
        assertEquals(listOf(AudioCodec.PCM) to 24, asked())
        assertEquals(before + 4, h.player.history.size, "one new config for each choice, and never none")
        assertSame(endpoint, h.config?.endpoint)
        assertEquals(emptyList(), h.calls.filter { it == "pause" || it == "stop" })
    }

    @Test
    fun belowApi31NothingAsksFor24Bit() = test(sdkInt = 30) { h ->
        h.speaker.setWanted(true)
        h.ready()
        assertEquals(16, assertNotNull(h.config).bitDepth)
        h.output.value = OutputFormat(48_000, 24, fromDevice = true)
        assertEquals(16, assertNotNull(h.config).bitDepth)
        h.matchOutput.value = false
        assertEquals(16, assertNotNull(h.config).bitDepth)
        h.streamFormat.value = StreamFormat.PCM
        assertEquals(16, assertNotNull(h.config).bitDepth)
    }

    @Test
    fun anOutputChangeThatAsksForTheSameKeepsTheConfig() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        val before = h.player.history.size
        h.output.value = OutputFormat(48_000, 24, fromDevice = true)
        h.output.value = OutputFormat(44_100, null, fromDevice = false)
        assertEquals(before, h.player.history.size)
    }

    @Test
    fun theStageFollowsTheVolumeOfTheDeviceItself() = test { h ->
        h.systemVolume.value = SystemVolume(60, muted = false)
        assertEquals(SystemVolume(60, muted = false), h.speaker.stage.value?.system)
        assertEquals(100, h.speaker.stage.value?.volumeLevel)
    }

    @Test
    fun theStageTellsOfAdjustedTimingOnlyWhileThePlayerDoes() = test { h ->
        assertEquals(false, h.speaker.stage.value?.timingAdjusted)
        h.player.connect(phase = AudioPhase.Playing, adjusted = true)
        assertEquals(true, h.speaker.stage.value?.timingAdjusted)
        h.player.connect(phase = AudioPhase.Playing)
        assertEquals(false, h.speaker.stage.value?.timingAdjusted)
    }

    @Test
    fun theStageCarriesWhatThisDeviceDecodesItsOutputAndItsVolume() = test { h ->
        val output = OutputFormat(48_000, 16, fromDevice = true)
        h.output.value = output
        h.probe.create(AudioCodec.FLAC).configure(AudioFormatSpec(AudioCodec.FLAC, 2, 44100, 16), null)
        val matched = SpeakerRequest(SpeakerCodec.PCM, 16, keepsTrackRate = false)
        assertEquals(LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, 100, muted = false, matched), h.speaker.stage.value)
        h.volume.setVolume(70)
        h.volume.setMuted(true)
        assertEquals(LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, 70, muted = true, matched), h.speaker.stage.value)
        h.streamFormat.value = StreamFormat.FLAC
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 24), h.speaker.stage.value?.asked)
        h.output.value = null
        assertEquals(null, h.speaker.stage.value?.output)
    }

    @Test
    fun aNewDelayReachesTheConnectedSpeakerAndChangesNothingElse() = test { h ->
        h.delayMs.value = 40
        h.speaker.setWanted(true)
        h.ready()
        val before = assertNotNull(h.config)
        assertEquals(-40, before.userDelayMs)
        h.player.connect(phase = AudioPhase.Playing)
        h.delayMs.value = 120
        assertEquals(listOf(null, before, before.copy(userDelayMs = -120)), h.player.history)
        assertSame(before.endpoint, h.config?.endpoint)
    }

    @Test
    fun tokenChangeRestartsWithANewEndpoint() = test { h ->
        h.speaker.setWanted(true)
        h.ready(seq = 1)
        val first = assertNotNull(h.config).endpoint
        h.connecting()
        h.token = "token-2"
        h.ready(seq = 2)
        val second = assertNotNull(h.config).endpoint as Endpoint.WebSocket
        assertNotSame(first, second)
        assertEquals("token-2", second.authToken)
    }

    @Test
    fun isPlayingFollowsTheAudioPhase() = test { h ->
        h.player.connect(phase = AudioPhase.Buffering)
        assertEquals(false, h.speaker.isPlaying.value)
        h.player.connect(phase = AudioPhase.Playing)
        assertTrue(h.speaker.isPlaying.value)
        h.player.state.value = PlayerState.Reconnecting(1, null, AudioStatus(AudioPhase.Playing, 500, false))
        assertTrue(h.speaker.isPlaying.value)
        h.player.state.value = PlayerState.Disabled
        assertEquals(false, h.speaker.isPlaying.value)
    }

    @Test
    fun streamingCoversTheBufferingAfterASeek() = test { h ->
        assertFalse(h.speaker.isStreaming.value)
        listOf(AudioPhase.Playing, AudioPhase.Buffering).forEach { phase ->
            h.player.connect(phase = phase)
            assertTrue(h.speaker.isStreaming.value, phase.name)
            h.player.state.value = PlayerState.Reconnecting(1, null, AudioStatus(phase, 500, false))
            assertTrue(h.speaker.isStreaming.value, phase.name)
        }
        h.player.connect(phase = AudioPhase.Idle)
        assertFalse(h.speaker.isStreaming.value)
        h.player.connect(phase = AudioPhase.Buffering)
        h.player.state.value = PlayerState.Disabled
        assertFalse(h.speaker.isStreaming.value)
    }

    @Test
    fun statusLogNeverCarriesTheTokenOrHost() {
        val lines = mutableListOf<String>()
        Logger.setLogWriters(
            object : LogWriter() {
                override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                    lines += "$tag $message"
                }
            },
        )
        try {
            test { h ->
                h.speaker.setWanted(true)
                h.ready()
                val config = assertNotNull(h.config)
                assertEquals("status Connecting, wire SPEC_1_0_RC2", statusLine(LocalSpeakerStatus.Connecting, config))
                h.player.state.value = PlayerState.Connecting(1)
                h.player.connect()
                advanceTimeBy(9_000)
                h.player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
                h.player.state.value = PlayerState.Failed(FailureCause.Unauthorized)
            }
        } finally {
            Logger.setLogWriters(platformLogWriter())
        }
        assertTrue(lines.any { it.startsWith("CasaAmp.Speaker status Connecting, wire SPEC_1_0_RC2") }, lines.toString())
        assertTrue(lines.any { it.endsWith("status Unavailable(notAccepted), wire SPEC_1_0_RC2") }, lines.toString())
        assertTrue(lines.none { "token-1" in it || "music.example.com" in it }, lines.toString())
    }

    @Test
    fun nameIsTheProvidedName() = test { h ->
        assertEquals("Living Room TV", h.speaker.name.value)
    }

    @Test
    fun renamingSavesTheNameAndReconnectsWithIt() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        val before = assertNotNull(h.config)
        assertTrue(h.speaker.rename("  Den Speaker "))
        assertEquals("Den Speaker", h.speaker.name.value)
        assertEquals(listOf("Den Speaker"), h.saved)
        val after = assertNotNull(h.config)
        assertEquals("Den Speaker", after.deviceName)
        assertNotSame(before, after)
    }

    @Test
    fun aBlankNameIsRefusedAndTheSameNameChangesNothing() = test { h ->
        h.speaker.setWanted(true)
        h.ready()
        val before = assertNotNull(h.config)
        assertFalse(h.speaker.rename("   "))
        assertTrue(h.speaker.rename("Living Room TV"))
        assertEquals("Living Room TV", h.speaker.name.value)
        assertEquals(emptyList(), h.saved)
        assertSame(before, h.config)
    }
}
