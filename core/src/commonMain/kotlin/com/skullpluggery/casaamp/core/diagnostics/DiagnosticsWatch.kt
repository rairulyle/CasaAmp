package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.ClientEvents
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.playback.PlaybackSource
import com.skullpluggery.casaamp.core.playback.sourceOf
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInEvents
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** `drops` counts since the app started. */
data class ConnectionHistory(
    val connectedAt: Long? = null,
    val connections: Int = 0,
    val drops: Int = 0,
    val lastFailure: ConnectionFailure? = null,
    val lastFailureAt: Long? = null,
)

/* Reads come by the dozen on every page: only one that was slow or failed tells anything. */
private val slow = 1.seconds

/* How long after a press on play each step of the start is written down. */
private const val START_FOLLOWED_MILLIS = 60_000L
private val reads = listOf("music/", "metadata/", "statistics/", "config/", "providers", "time", "auth/me", "auth/scopes", "auth/providers", "auth/signin_methods", "players/all", "player_queues/all", "player_queues/items", "player_queues/get")

internal fun isTelling(command: String, outcome: CallOutcome, took: Duration): Boolean =
    outcome != CallOutcome.GivenUp && (outcome != CallOutcome.Answered || took >= slow || reads.none(command::startsWith))

internal fun textOf(outcome: CallOutcome): String = when (outcome) {
    CallOutcome.Answered -> "answered"
    is CallOutcome.Refused -> "refused with error ${outcome.errorCode}"
    CallOutcome.NoReply -> "no reply"
    CallOutcome.NoConnection -> "no connection"
    CallOutcome.GivenUp -> "given up"
}

internal fun textOf(failure: ConnectionFailure): String =
    listOfNotNull(failure.trouble.name, failure.httpStatus?.let { "HTTP $it" }, failure.error).joinToString(", ")

/** Writes into the log what the app does with its server and its speakers, and remembers of it what a report tells. */
class DiagnosticsWatch(private val ring: LogRing, private val aliases: Aliases, private val now: () -> Long) : ClientEvents, SignInEvents {
    private val history = MutableStateFlow(ConnectionHistory())
    private val timer = MutableStateFlow(StartTimer())

    val connection: ConnectionHistory get() = history.value
    val lastStart: MusicStart? get() = timer.value.last

    private val check = MutableStateFlow<AddressCheck?>(null)
    private val attempt = MutableStateFlow<SignInAttempt?>(null)

    /** What the address on the sign-in screen last answered. */
    val lastCheck: AddressCheck? get() = check.value
    val lastSignIn: SignInAttempt? get() = attempt.value

    override fun calling(command: String, args: JsonObject?) {
        if (!startsMusic(command)) return
        val thing = askedThingOf(command, args)
        timer.update { it.asked(command, thing, now()) }
        ring.add("Command", listOfNotNull("$command sent", thing).joinToString(", "))
    }

    override fun called(command: String, outcome: CallOutcome, took: Duration) {
        timer.update { it.answered(command, outcome, took) }
        attempt.update { it?.called(command, outcome) }
        if (isTelling(command, outcome, took)) ring.add("Command", "$command ${textOf(outcome)} after ${took.inWholeMilliseconds} ms")
    }

    override fun failed(failure: ConnectionFailure, errand: Boolean) {
        ring.add("Connection", if (errand) "a second connection failed, ${textOf(failure)}" else "failed, ${textOf(failure)}")
        attempt.update { it?.failed(failure) }
        if (errand) return
        history.update { it.copy(connectedAt = null, drops = it.drops + if (it.connectedAt != null) 1 else 0, lastFailure = failure, lastFailureAt = now()) }
    }

    override fun begun(method: SignInMethod?, addressInput: String) {
        attempt.value = SignInAttempt(method, ServerAddress.parse(addressInput)?.baseUrl, now())
        ring.add("SignIn", "begun, ${method?.name ?: "an account kept here"}")
    }

    override fun ended(result: SignInResult?) = tellEnd { it.ended(result) }

    /** For a sign-in that ended before the session heard of it, in the browser for instance. */
    fun stopped(why: String) = tellEnd { it.stopped(why) }

    private fun tellEnd(end: (SignInAttempt) -> SignInAttempt) {
        attempt.update { it?.let(end) }
        attempt.value?.let { ring.add("SignIn", it.words) }
    }

    /** Asks an address whether a server is there, and remembers what came of it. */
    suspend fun checking(baseUrl: String, ask: suspend (onFailure: (ConnectionFailure) -> Unit) -> ServerInfo?): ServerInfo? {
        var failure: ConnectionFailure? = null
        var info: ServerInfo? = null
        try {
            return ask { failure = it }.also { info = it }
        } catch (e: ClientCertificateRequiredException) {
            failure = ConnectionFailure(ConnectionTrouble.CERTIFICATE_WANTED)
            throw e
        } catch (e: LocalNetworkDeniedException) {
            failure = ConnectionFailure(ConnectionTrouble.LOCAL_NETWORK_DENIED)
            throw e
        } finally {
            /* One that was cancelled is of an address that is still being typed. */
            if (info != null || failure != null) {
                check.value = AddressCheck(baseUrl, now(), info, failure)
                ring.add("Address", failure?.let { "failed, ${textOf(it)}" } ?: "a server answered, ${info?.serverVersion}, schema ${info?.schemaVersion}")
            }
        }
    }

    fun follow(
        scope: CoroutineScope,
        connection: Flow<ConnectionState>,
        session: Flow<SessionState>,
        selected: Flow<Player?>,
        players: Flow<List<Player>>,
        queues: Flow<Map<String, PlayerQueue>>,
        stoppedEarly: Flow<String> = emptyFlow(),
    ) {
        connection.onEach(::connectionIs).launchIn(scope)
        session.map(::lineOf).distinctUntilChanged().onEach { ring.add("Session", it) }.launchIn(scope)
        stoppedEarly.onEach { ring.add("Playing", "${aliases.speaker(it)} stopped soon after the start, though nothing here stopped it") }.launchIn(scope)
        val sources = combine(selected, players, queues) { player, all, queueMap -> player?.let { sourceOf(it, all, queueMap) } }
        sources.map { source -> source?.let(::stepOf) }.distinctUntilChanged().onEach { step ->
            val since = timer.value.last?.let { now() - it.atMillis }
            if (step != null && since != null && since < START_FOLLOWED_MILLIS) ring.add("Start", "after $since ms $step")
        }.launchIn(scope)
        sources.map { source ->
                val title = source?.title?.ifEmpty { null }
                val heard = source?.isPlaying == true && !source.isStarting
                val before = timer.value.last
                timer.update { it.playing(playingItemOf(source, title, heard), now()) }
                timer.value.last?.let { tellStart(before, it) }
                if (source == null) "no speaker selected" else lineOf(source.player, source.state.name.lowercase(), source.isStarting, title, source.activeQueue?.itemCount)
            }.distinctUntilChanged().onEach { ring.add("Playing", it) }.launchIn(scope)
        players.map { all -> all.map { it.playerId to it.available } }.distinctUntilChanged().map { all -> all.count { it.second } to all.size }
            .distinctUntilChanged().onEach { (available, all) -> ring.add("Speakers", "$available of $all available") }.launchIn(scope)
    }

    /* The queue and its speaker are told of apart, and a speaker that has yet to change to a new stream has no position. */
    private fun stepOf(source: PlaybackSource): String {
        val queue = source.activeQueue
        val speaker = source.leader.activeProtocol?.domain?.ifEmpty { null } ?: source.leader.provider.substringBefore("--")
        return listOfNotNull(
            "queue ${queue?.state?.name?.lowercase() ?: "none"}",
            "${codeOf(speaker)} speaker ${source.leader.playbackState.name.lowercase()}",
            "server works on a start".takeIf { queue?.extras?.starting == true },
            queue?.let(::positionTextOf),
            source.transportQueue?.currentItem?.let { aliases.item(it.title) },
            queue?.let { "${it.itemCount} in the queue" },
        ).joinToString(", ")
    }

    private fun positionTextOf(queue: PlayerQueue): String = when {
        queue.gaveUpWaiting -> "no position told, counted all the same"
        queue.startsBy != null -> "no position told yet"
        else -> "told at ${(queue.elapsedTime * 10).toLong() / 10.0} s"
    }

    private fun playingItemOf(source: PlaybackSource?, title: String?, heard: Boolean): PlayingItem {
        val item = source?.transportQueue?.currentItem
        val provider = item?.streamDetails?.provider ?: item?.mediaItem?.providerMappings?.firstOrNull { it.available }?.providerInstance
        return PlayingItem(item?.queueItemId ?: title, heard, source?.activeQueue?.itemCount, provider?.ifEmpty { null }?.let { codeOf(it.substringBefore("--")) }, positionTold = source?.activeQueue?.gaveUpWaiting != true)
    }

    private fun tellStart(before: MusicStart?, now: MusicStart) {
        now.namedAfter?.takeIf { before?.namedAfter == null }?.let {
            ring.add("Playing", listOfNotNull("another item named ${it.inWholeMilliseconds} ms after it was asked for", now.items?.let { count -> "$count in the queue" }, now.source?.let { from -> "from $from" }).joinToString(", "))
        }
        now.heardAfter?.takeIf { before?.heardAfter == null }?.let { ring.add("Playing", "${if (now.positionTold) "heard" else "no position told, taken as heard"} ${it.inWholeMilliseconds} ms after it was asked for") }
    }

    private fun connectionIs(state: ConnectionState) {
        when (state) {
            is ConnectionState.Connected -> {
                history.update { it.copy(connectedAt = now(), connections = it.connections + 1) }
                ring.add("Connection", "connected, server ${state.server.serverVersion}, schema ${state.server.schemaVersion}")
            }
            is ConnectionState.Connecting -> ring.add("Connection", "connecting, attempt ${state.attempt + 1}")
            ConnectionState.Disconnected -> {
                history.update { it.copy(connectedAt = null) }
                ring.add("Connection", "disconnected")
            }
        }
    }

    private fun lineOf(state: SessionState): String = when (state) {
        is SessionState.Ready -> "signed in"
        is SessionState.Connecting -> "waiting for the connection"
        is SessionState.SignedOut -> "signed out"
    }

    private fun lineOf(player: Player, state: String, starting: Boolean, title: String?, items: Int?): String = listOfNotNull(
        aliases.speaker(player.playerId),
        state,
        "starting".takeIf { starting },
        "unavailable".takeIf { !player.available },
        title?.let(aliases::item),
        items?.let { "$it in the queue" },
    ).joinToString(", ")
}
