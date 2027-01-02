package com.skullpluggery.casaamp.diagnostics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.audio.PlayingAudio
import com.skullpluggery.casaamp.core.diagnostics.Aliases
import com.skullpluggery.casaamp.core.diagnostics.BuildFacts
import com.skullpluggery.casaamp.core.diagnostics.DeviceFacts
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsReport
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsWatch
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import com.skullpluggery.casaamp.core.diagnostics.OwnSpeakerFacts
import com.skullpluggery.casaamp.core.diagnostics.ReportRow
import com.skullpluggery.casaamp.core.diagnostics.ScreenFacts
import com.skullpluggery.casaamp.core.diagnostics.addressOf
import com.skullpluggery.casaamp.core.diagnostics.roundTripOf
import com.skullpluggery.casaamp.core.network.AddressPlace
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.OutputDetector
import com.skullpluggery.casaamp.playback.OutputWatch
import com.skullpluggery.casaamp.update.thisBuild
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/* A server or a name server that does not answer must not hold up the report about it. */
private val askingWait = 3.seconds

/** What only the window knows: `form` in the words of `DeviceFacts`. */
data class WindowFacts(val form: String, val rows: List<ReportRow>, val screen: ScreenFacts? = null)

/** What the server and the network had to be asked for. */
class AskedFacts(val offer: SignInOffer? = null, val place: AddressPlace? = null)

class ReportSource(
    private val context: Context,
    private val session: MaSession,
    private val signIn: SignInCalls,
    private val clock: ServerClock,
    private val selected: SelectedSpeaker,
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val audio: PlayingAudio,
    private val speaker: LocalSpeaker,
    private val output: OutputDetector,
    private val sound: OutputWatch,
    private val providers: ProvidersRepository,
    private val preferences: Preferences,
    private val localNetwork: LocalNetworkPermission,
    private val car: CarConnected,
    private val watch: DiagnosticsWatch,
    private val aliases: Aliases,
    private val ring: LogRing,
    private val crashes: CrashFile,
    private val touches: TouchRecord,
) {
    suspend fun ask(): AskedFacts = coroutineScope {
        val state = session.state.value
        val signedOut = state is SessionState.SignedOut
        val server = if (state is SessionState.Ready) state.baseUrl to state.server else watch.lastCheck?.takeIf { signedOut }?.let { check -> check.info?.let { check.baseUrl to it } }
        val offer = async { server?.let { (baseUrl, info) -> withTimeoutOrNull(askingWait) { signIn.offer(CheckedServer(baseUrl, info.name.orEmpty(), info.serverId)) } } }
        val place = async { addressOf(state, watch.lastCheck, watch.lastSignIn)?.let(ServerAddress::parse)?.let { withTimeoutOrNull(askingWait) { placeOfName(it.host) } } }
        AskedFacts(offer.await(), place.await())
    }

    fun take(window: WindowFacts, asked: AskedFacts): DiagnosticsReport {
        val now = System.currentTimeMillis()
        val stop = speaker.lastStop
        touches.set(false)
        return DiagnosticsReport(
            takenAt = now,
            build = BuildFacts(thisBuild, context.installedBy(), listOfNotNull("car screens".takeIf { BuildConfig.CAR_TEMPLATES }, "Google Play's rules".takeIf { BuildConfig.PLAY_STORE })),
            device = DeviceFacts(
                model = "${Build.MANUFACTURER} ${Build.MODEL}",
                system = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                form = window.form,
                localNetwork = localNetwork.state.value.access,
                vpnActive = context.vpnActive(),
                more = window.rows + lookRows() + context.systemRows(now) + ReportRow("In a car", yesOrNo(car.connected.value)),
            ),
            session = session.state.value,
            accounts = session.accounts.value,
            place = asked.place,
            connection = watch.connection,
            roundTrip = roundTripOf(clock.roundTrips.value),
            offer = asked.offer,
            selected = selected.selected.value,
            ownPlayerId = selected.ownPlayerId.value,
            players = players.players.value,
            queues = queues.queues.value,
            playing = audio.now.value,
            lastStart = watch.lastStart,
            lastCheck = watch.lastCheck,
            lastSignIn = watch.lastSignIn,
            own = OwnSpeakerFacts(
                used = preferences.useAsSpeaker.value,
                status = speaker.statusText,
                asksFor = speaker.asksFor,
                lastStop = stop?.cause,
                lastStopAt = stop?.let { now - (SystemClock.elapsedRealtime() - it.atElapsedMs) },
                name = speaker.name.value,
                streamFormat = preferences.streamFormat.value,
                matchOutput = preferences.matchOutput.value,
                highSampleRates = preferences.highSampleRates.value,
                output = output.output.value,
                stage = speaker.stage.value,
                sound = sound.rows,
            ),
            providers = providers.names.value,
            aliases = aliases,
            crash = crashes.read(),
            log = ring.lines.value,
            screen = window.screen,
        )
    }

    /** Once the report has left the device, or was copied to. */
    fun reported() = crashes.delete()

    private fun lookRows() = listOf(
        ReportRow("Look", listOf(preferences.colorSource.value, preferences.nowPlayingLook.value).joinToString(", ") { it.name.lowercase() }),
        ReportRow("Lyrics look", preferences.lyricsLook.value.name.lowercase()),
        ReportRow("Reduce effects", if (preferences.reduceEffects.value) "on" else "off"),
        ReportRow("Lyrics", if (preferences.showLyrics.value) "on" else "off"),
    )
}
